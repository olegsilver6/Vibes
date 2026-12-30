package com.vibex.vibes.data.net

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class TmdbImageFallbackInterceptorTest {

    @Test
    fun fallsBackToMirrorOnPrimaryIoExceptionAndSticksAfterTwoFailures() {
        var now = 1_000L
        val requestedHosts = mutableListOf<String>()
        val interceptor = TmdbImageFallbackInterceptor(
            mirrors = listOf("image.tmdb.org", "imagetmdb.com", "nl.imagetmdb.com"),
            clockMs = { now },
            failoverDurationMs = 60_000L
        )
        val client = OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .addInterceptor { chain ->
                val host = chain.request().url.host
                requestedHosts.add(host)
                if (host == "image.tmdb.org") {
                    throw IOException("Connection reset")
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_2)
                    .code(200)
                    .message("OK")
                    .body("img".toResponseBody())
                    .build()
            }
            .build()

        val req = Request.Builder().url("https://image.tmdb.org/t/p/w185/test.jpg").build()

        client.newCall(req).execute().use { assertEquals(200, it.code) }
        assertEquals(listOf("image.tmdb.org", "imagetmdb.com"), requestedHosts)
        assertEquals("imagetmdb.com", interceptor.currentPreferredHost())

        requestedHosts.clear()
        client.newCall(req).execute().use { assertEquals(200, it.code) }
        assertEquals(listOf("imagetmdb.com"), requestedHosts)

        // After TTL expires, primary is tried again
        now += 61_000L
        requestedHosts.clear()
        client.newCall(req).execute().use { assertEquals(200, it.code) }
        assertEquals(listOf("image.tmdb.org", "imagetmdb.com"), requestedHosts)
    }

    @Test
    fun fallsBackToNextMirrorOn5xxResponse() {
        val requestedHosts = mutableListOf<String>()
        val interceptor = TmdbImageFallbackInterceptor(
            mirrors = listOf("image.tmdb.org", "imagetmdb.com", "nl.imagetmdb.com")
        )
        val client = OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .addInterceptor { chain ->
                val host = chain.request().url.host
                requestedHosts.add(host)
                val code = if (host == "image.tmdb.org") 502 else 200
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_2)
                    .code(code)
                    .message(if (code == 200) "OK" else "Bad Gateway")
                    .body("x".toResponseBody())
                    .build()
            }
            .build()

        val req = Request.Builder().url("https://image.tmdb.org/t/p/w500/poster.jpg").build()
        client.newCall(req).execute().use { assertEquals(200, it.code) }
        assertEquals(listOf("image.tmdb.org", "imagetmdb.com"), requestedHosts)
    }

    @Test
    fun doesNotFailOverOn404AndKeepsPrimaryPreferred() {
        val requestedHosts = mutableListOf<String>()
        val interceptor = TmdbImageFallbackInterceptor(
            mirrors = listOf("image.tmdb.org", "imagetmdb.com", "nl.imagetmdb.com")
        )
        val client = OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .addInterceptor { chain ->
                requestedHosts.add(chain.request().url.host)
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_2)
                    .code(404)
                    .message("Not Found")
                    .body("missing".toResponseBody())
                    .build()
            }
            .build()

        val req = Request.Builder().url("https://image.tmdb.org/t/p/w500/missing.jpg").build()
        client.newCall(req).execute().use { assertEquals(404, it.code) }
        client.newCall(req).execute().use { assertEquals(404, it.code) }
        client.newCall(req).execute().use { assertEquals(404, it.code) }

        assertEquals(listOf("image.tmdb.org", "image.tmdb.org", "image.tmdb.org"), requestedHosts)
        assertEquals("image.tmdb.org", interceptor.currentPreferredHost())
    }

    @Test
    fun fallsBackOn403And429() {
        for (statusCode in listOf(403, 429)) {
            val requestedHosts = mutableListOf<String>()
            val interceptor = TmdbImageFallbackInterceptor(
                mirrors = listOf("image.tmdb.org", "imagetmdb.com", "nl.imagetmdb.com")
            )
            val client = OkHttpClient.Builder()
                .addInterceptor(interceptor)
                .addInterceptor { chain ->
                    val host = chain.request().url.host
                    requestedHosts.add(host)
                    val code = if (host == "image.tmdb.org") statusCode else 200
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_2)
                        .code(code)
                        .message(if (code == 200) "OK" else "Error")
                        .body("x".toResponseBody())
                        .build()
                }
                .build()

            val req = Request.Builder().url("https://image.tmdb.org/t/p/w500/poster.jpg").build()
            client.newCall(req).execute().use { assertEquals(200, it.code) }
            assertEquals(listOf("image.tmdb.org", "imagetmdb.com"), requestedHosts)
        }
    }
}
