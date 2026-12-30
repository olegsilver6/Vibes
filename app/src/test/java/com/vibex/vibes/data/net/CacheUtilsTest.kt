package com.vibex.vibes.data.net

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class CacheUtilsTest {

    @Test
    fun ttlLruCache_respectsTtlExpiration() {
        var now = 1_000L
        val cache = TtlLruCache<String, String>(maxSize = 4, ttlMs = 5_000L, clockMs = { now })

        cache.put("a", "1")
        assertEquals("1", cache.get("a"))

        now += 4_999L
        assertEquals("1", cache.get("a"))

        now += 1L
        assertNull(cache.get("a"))
        assertEquals(0, cache.size())
    }

    @Test
    fun ttlLruCache_evictsLeastRecentlyUsed() {
        val cache = TtlLruCache<String, Int>(maxSize = 2, ttlMs = 0L)

        cache.put("a", 1)
        cache.put("b", 2)
        // Touch "a" so "b" becomes LRU
        assertEquals(1, cache.get("a"))
        cache.put("c", 3)

        assertEquals(1, cache.get("a"))
        assertNull(cache.get("b"))
        assertEquals(3, cache.get("c"))
    }

    @Test
    fun ttlLruCache_zeroTtlNeverExpires() {
        var now = 0L
        val cache = TtlLruCache<String, String>(maxSize = 2, ttlMs = 0L, clockMs = { now })
        cache.put("k", "v")
        now = Long.MAX_VALUE / 2
        assertEquals("v", cache.get("k"))
    }

    @Test
    fun singleFlight_deduplicatesConcurrentCalls() = runTest {
        val sf = SingleFlight<String, String>()
        val invocations = AtomicInteger(0)

        val results = coroutineScope {
            (1..5).map {
                async {
                    sf.execute("key") {
                        invocations.incrementAndGet()
                        delay(50)
                        "value"
                    }
                }
            }.awaitAll()
        }

        assertEquals(1, invocations.get())
        assertEquals(List(5) { "value" }, results)
    }

    @Test
    fun singleFlight_waiterRetriesWhenLeaderCancelled() = runTest {
        val sf = SingleFlight<String, String>()
        val invocations = AtomicInteger(0)
        var waiterResult: String? = null

        val leader = launch {
            sf.execute("k") {
                invocations.incrementAndGet()
                delay(5_000)
                "leader"
            }
        }
        testScheduler.runCurrent()

        val waiter = launch {
            waiterResult = sf.execute("k") {
                invocations.incrementAndGet()
                delay(10)
                "waiter"
            }
        }
        testScheduler.runCurrent()

        leader.cancel()
        testScheduler.advanceUntilIdle()
        waiter.join()

        assertEquals(2, invocations.get())
        assertEquals("waiter", waiterResult)
    }

    @Test
    fun singleFlight_propagatesExceptionAndClearsInFlight() = runTest {
        val sf = SingleFlight<String, String>()
        val calls = AtomicInteger(0)

        val failed = runCatching {
            sf.execute("err") {
                calls.incrementAndGet()
                throw IllegalStateException("boom")
            }
        }
        assertTrue(failed.isFailure)
        assertEquals("boom", failed.exceptionOrNull()?.message)

        val recovered = sf.execute("err") {
            calls.incrementAndGet()
            "ok"
        }
        assertEquals("ok", recovered)
        assertEquals(2, calls.get())
    }
}
