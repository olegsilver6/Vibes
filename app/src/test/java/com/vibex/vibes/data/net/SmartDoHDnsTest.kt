package com.vibex.vibes.data.net

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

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

    @Test
    fun lookup_stopsAfterSingleValidIpFromPrimaryDoH() {
        val dohHosts = mutableListOf<String>()
        val failingSystemDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                throw UnknownHostException("blocked")
        }
        val dohClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                dohHosts.add(chain.request().url.host)
                val body = """{"Status":0,"Answer":[{"name":"a.example.","type":1,"TTL":60,"data":"93.184.216.34"}]}"""
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()

        val dns = SmartDoHDns(systemDns = failingSystemDns, dohClient = dohClient)
        val result = dns.lookup("a.example")

        assertEquals(listOf("93.184.216.34"), result.map { it.hostAddress })
        assertEquals(listOf("1.1.1.1"), dohHosts)
    }

    @Test
    fun lookup_fallsBackToSecondaryDoHAndTemporarilyBypassesBrokenSystemDns() {
        var now = 10_000L
        val systemCalls = AtomicInteger(0)
        val dohHosts = mutableListOf<String>()
        val failingSystemDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                systemCalls.incrementAndGet()
                throw UnknownHostException("timeout")
            }
        }
        val dohClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val host = chain.request().url.host
                dohHosts.add(host)
                if (host == "1.1.1.1") throw IOException("reset")
                val body = """{"Status":0,"Answer":[{"name":"b.example.","type":1,"TTL":60,"data":"1.2.3.4"}]}"""
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()

        val dns = SmartDoHDns(systemDns = failingSystemDns, dohClient = dohClient, clockMs = { now })

        dns.lookup("first.example")
        dns.lookup("second.example")
        assertEquals(2, systemCalls.get())
        assertEquals(listOf("1.1.1.1", "8.8.8.8", "1.1.1.1", "8.8.8.8"), dohHosts)

        // Third distinct host within bypass window skips system DNS
        dns.lookup("third.example")
        assertEquals(2, systemCalls.get())

        // After 5m bypass expires, system DNS is probed again
        now += 5L * 60_000L
        dns.lookup("fourth.example")
        assertEquals(3, systemCalls.get())
    }
}
