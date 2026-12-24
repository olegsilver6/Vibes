package com.vibex.vibes.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartDoHDnsTest {

    @Test
    fun parseDoHJson_extractsValidARecordsAndSkipsCnameAndLoopback() {
        val sample = """
            {
              "Status": 0,
              "Answer": [
                {"name": "image.tmdb.org.", "type": 5, "TTL": 300, "data": "tmdb-image-prod.b-cdn.net."},
                {"name": "tmdb-image-prod.b-cdn.net.", "type": 1, "TTL": 120, "data": "79.127.134.227"},
                {"name": "evil.local.", "type": 1, "TTL": 60, "data": "127.0.0.1"},
                {"name": "zero.local.", "type": 1, "TTL": 60, "data": "0.0.0.0"},
                {"name": "api.themoviedb.org.", "type": 1, "TTL": 60, "data": "3.173.161.72"}
              ]
            }
        """.trimIndent()

        val ips = SmartDoHDns.parseDoHJson(sample)
        assertEquals(listOf("79.127.134.227", "3.173.161.72"), ips)
    }

    @Test
    fun parseDoHJson_returnsEmptyOnNoAnswerOrInvalidJson() {
        assertTrue(SmartDoHDns.parseDoHJson("""{"Status": 3}""").isEmpty())
        assertTrue(SmartDoHDns.parseDoHJson("not json").isEmpty())
    }

    @Test
    fun isLocalOrLiteralIp_detectsLocalhostAndIpLiterals() {
        assertTrue(SmartDoHDns.isLocalOrLiteralIp("localhost"))
        assertTrue(SmartDoHDns.isLocalOrLiteralIp("127.0.0.1"))
        assertTrue(SmartDoHDns.isLocalOrLiteralIp("::1"))
        assertTrue(SmartDoHDns.isLocalOrLiteralIp("192.168.1.100"))
        assertFalse(SmartDoHDns.isLocalOrLiteralIp("api.themoviedb.org"))
        assertFalse(SmartDoHDns.isLocalOrLiteralIp("image.tmdb.org"))
    }
}
