package com.vibex.vibes.torrserver

import kotlinx.coroutines.test.runTest
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrServerClientTest {

    @Test
    fun normalizeBaseUrl_handlesSchemesSlashesAndBlanks() {
        assertEquals("", TorrServerClient.normalizeBaseUrl(""))
        assertEquals("", TorrServerClient.normalizeBaseUrl("   "))
        assertEquals("http://192.168.0.10:8090", TorrServerClient.normalizeBaseUrl("192.168.0.10:8090"))
        assertEquals("http://192.168.0.10:8090", TorrServerClient.normalizeBaseUrl("  192.168.0.10:8090/  "))
        assertEquals("http://192.168.0.10:8090", TorrServerClient.normalizeBaseUrl("http://192.168.0.10:8090///"))
        assertEquals("https://ts.example.com", TorrServerClient.normalizeBaseUrl("HTTPS://ts.example.com/"))
    }

    @Test
    fun authHeaderForUrl_matchesOnlyConfiguredSchemeHostAndPort() {
        val client = TorrServerClient()
        client.configureExternal("192.168.0.10:8090/", "alice", "secret")
        val expected = Credentials.basic("alice", "secret", Charsets.UTF_8)

        assertEquals(expected, client.authHeaderForUrl("http://192.168.0.10:8090/stream/video.mkv?play"))
        assertEquals(expected, client.authHeaderForUrl("http://192.168.0.10:8090/echo"))
        assertNull(client.authHeaderForUrl("https://192.168.0.10:8090/stream/video.mkv"))
        assertNull(client.authHeaderForUrl("http://192.168.0.10:8091/stream/video.mkv"))
        assertNull(client.authHeaderForUrl("http://192.168.0.11:8090/stream/video.mkv"))
        assertNull(client.authHeaderForUrl("https://api.themoviedb.org/3/movie/1"))
    }

    @Test
    fun authHeaderForUrl_returnsNullWhenCredentialsBlankOrEmbedded() {
        val client = TorrServerClient()
        client.configureExternal("http://192.168.0.10:8090", "", "")
        assertNull(client.authHeaderForUrl("http://192.168.0.10:8090/echo"))

        client.configureExternal("http://192.168.0.10:8090", "user", "pass")
        client.configureEmbedded()
        assertEquals("http://127.0.0.1:9085", client.currentBaseUrl())
        assertNull(client.authHeaderForUrl("http://127.0.0.1:9085/echo"))
        assertNull(client.authHeaderForUrl("http://192.168.0.10:8090/echo"))
    }

    @Test
    fun streamHttpClient_reusesBasePoolsAndAddsAuthOnlyForConfiguredEndpoint() {
        val capturedAuth = mutableMapOf<String, String?>()
        val base = OkHttpClient.Builder().build()

        val client = TorrServerClient(baseHttpClient = base)
        client.configureExternal("http://192.168.0.10:8090", "alice", "secret")

        assertSame(base.connectionPool, client.streamHttpClient.connectionPool)
        assertSame(base.dispatcher, client.streamHttpClient.dispatcher)

        val captureClient = client.streamHttpClient.newBuilder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                capturedAuth[url] = chain.request().header("Authorization")
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("ok".toResponseBody())
                    .build()
            }
            .build()

        val matchingUrl = "http://192.168.0.10:8090/stream/movie.mkv?play"
        val otherUrl = "http://example.com/other.mkv"
        captureClient.newCall(Request.Builder().url(matchingUrl).build()).execute().close()
        captureClient.newCall(Request.Builder().url(otherUrl).build()).execute().close()

        assertEquals(Credentials.basic("alice", "secret", Charsets.UTF_8), capturedAuth[matchingUrl])
        assertNull(capturedAuth[otherUrl])
    }

    @Test
    fun postJsonHelpers_sendExpectedActionsAndDecodeResponses() = runTest {
        val recordedBodies = mutableListOf<String>()
        val base = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val buf = Buffer()
                req.body?.writeTo(buf)
                val bodyStr = buf.readUtf8()
                recordedBodies.add(bodyStr)
                val responseJson = when {
                    bodyStr.contains("\"action\":\"add\"") -> """{"hash":"abc123","title":"Test","file_stats":[]}"""
                    bodyStr.contains("\"action\":\"get\"") -> """{"hash":"abc123","title":"Test","active_peers":5}"""
                    bodyStr.contains("\"action\":\"list\"") -> """[{"hash":"abc123","title":"Test"}]"""
                    else -> """{}"""
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val client = TorrServerClient(baseHttpClient = base)
        val added = client.addTorrent(link = "magnet:?xt=urn:btih:abc123", title = "Test??")
        val got = client.getTorrent("abc123")
        val list = client.listTorrents()
        client.dropTorrent("abc123")

        assertNotNull(added)
        assertEquals("abc123", added?.hash)
        assertEquals(5, got?.activePeers)
        assertEquals(1, list.size)
        assertEquals("abc123", list[0].hash)
        assertEquals(4, recordedBodies.size)
        assertTrue(recordedBodies[0].contains("\"action\":\"add\""))
        assertTrue(recordedBodies[0].contains("\"title\":\"Test?\""))
        assertTrue(recordedBodies[1].contains("\"action\":\"get\""))
        assertTrue(recordedBodies[2].contains("\"action\":\"list\""))
        assertTrue(recordedBodies[3].contains("\"action\":\"drop\""))
    }
}
