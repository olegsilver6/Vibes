package com.vibex.vibes.data.net

import android.util.Log
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * OkHttp interceptor that transparently fails over `image.tmdb.org` requests
 * to healthy Lampa-compatible TMDB image mirrors when the primary CDN resets,
 * times out, or returns a non-2xx status.
 */
class TmdbImageFallbackInterceptor(
    internal val mirrors: List<String> = DEFAULT_MIRRORS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val failoverDurationMs: Long = FAILOVER_DURATION_MS
) : Interceptor {

    private val preferredIndex = AtomicInteger(0)
    private val consecutivePrimaryFailures = AtomicInteger(0)
    private val failoverUntilMs = AtomicLong(0L)

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (original.url.host != PRIMARY_HOST || !original.url.encodedPath.startsWith("/t/p/")) {
            return chain.proceed(original)
        }

        val now = clockMs()
        var startIdx = preferredIndex.get()
        if (startIdx != 0 && now >= failoverUntilMs.get()) {
            preferredIndex.compareAndSet(startIdx, 0)
            startIdx = 0
        }

        val orderedIndices = (0 until mirrors.size).map { (startIdx + it) % mirrors.size }
        var lastError: IOException? = null
        var lastResponse: Response? = null

        for (i in orderedIndices) {
            val host = mirrors[i]
            val targetUrl = original.url.newBuilder().host(host).build()
            val req = if (host == original.url.host) original else original.newBuilder().url(targetUrl).build()

            try {
                val resp = chain.proceed(req)
                if (resp.isSuccessful) {
                    if (i == 0) {
                        consecutivePrimaryFailures.set(0)
                        preferredIndex.set(0)
                    } else if (preferredIndex.get() != i) {
                        preferredIndex.set(i)
                        failoverUntilMs.set(clockMs() + failoverDurationMs)
                    }
                    return resp
                }
                val code = resp.code
                runCatching {
                    Log.w(TAG, "HTTP $code from $host for ${original.url.encodedPath}")
                }
                if (i == 0) onPrimaryFailure()
                lastResponse?.close()
                lastResponse = resp
                resp.close()
                lastResponse = null
                lastError = IOException("HTTP $code from $host")
            } catch (e: IOException) {
                runCatching {
                    Log.w(TAG, "Failed $host for ${original.url.encodedPath}: ${e::class.java.simpleName}: ${e.message}")
                }
                if (i == 0) onPrimaryFailure()
                lastError = e
            }
        }

        throw lastError ?: IOException("All TMDB image mirrors failed for ${original.url.encodedPath}")
    }

    private fun onPrimaryFailure() {
        val count = consecutivePrimaryFailures.incrementAndGet()
        if (count >= 2 && mirrors.size > 1) {
            preferredIndex.set(1)
            failoverUntilMs.set(clockMs() + failoverDurationMs)
        }
    }

    internal fun currentPreferredHost(): String = mirrors[preferredIndex.get().coerceIn(0, mirrors.lastIndex)]

    companion object {
        private const val TAG = "TmdbImageFallback"
        private const val PRIMARY_HOST = "image.tmdb.org"
        private const val FAILOVER_DURATION_MS = 5L * 60L * 1000L
        val DEFAULT_MIRRORS = listOf("image.tmdb.org", "imagetmdb.com", "nl.imagetmdb.com")
    }
}
