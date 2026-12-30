package com.vibex.vibes.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe LRU cache with optional per-entry TTL.
 * When [ttlMs] <= 0L, entries never expire by time.
 */
class TtlLruCache<K : Any, V : Any>(
    private val maxSize: Int,
    private val ttlMs: Long,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    private data class Entry<V>(
        val value: V,
        val expiresAtMs: Long
    )

    private val lock = Any()
    private val map = LinkedHashMap<K, Entry<V>>(16, 0.75f, true)

    fun get(key: K): V? = synchronized(lock) {
        val entry = map[key] ?: return null
        if (ttlMs > 0L && clockMs() >= entry.expiresAtMs) {
            map.remove(key)
            return null
        }
        entry.value
    }

    fun put(key: K, value: V) = synchronized(lock) {
        if (maxSize <= 0) return@synchronized
        val expiresAt = if (ttlMs > 0L) clockMs() + ttlMs else Long.MAX_VALUE
        map[key] = Entry(value, expiresAt)
        val iterator = map.entries.iterator()
        while (map.size > maxSize && iterator.hasNext()) {
            iterator.next()
            iterator.remove()
        }
    }

    fun remove(key: K) = synchronized(lock) {
        map.remove(key)
        Unit
    }

    fun clear() = synchronized(lock) {
        map.clear()
    }

    fun size(): Int = synchronized(lock) {
        map.size
    }
}

/**
 * Deduplicates concurrent suspend calls sharing the same key.
 * If the leader coroutine is cancelled while waiters are still active,
 * a waiter retries and becomes the new leader.
 */
class SingleFlight<K : Any, V> {
    private val inFlight = ConcurrentHashMap<K, CompletableDeferred<V>>()

    suspend fun execute(key: K, block: suspend () -> V): V {
        while (true) {
            currentCoroutineContext().ensureActive()
            val mine = CompletableDeferred<V>()
            val existing = inFlight.putIfAbsent(key, mine)
            if (existing != null) {
                try {
                    return existing.await()
                } catch (ce: CancellationException) {
                    if (!currentCoroutineContext().isActive) throw ce
                    // Leader was cancelled while we are still active — retry
                    continue
                }
            }
            return try {
                val result = block()
                mine.complete(result)
                result
            } catch (ce: CancellationException) {
                mine.cancel(ce)
                throw ce
            } catch (t: Throwable) {
                mine.completeExceptionally(t)
                throw t
            } finally {
                inFlight.remove(key, mine)
            }
        }
    }
}
