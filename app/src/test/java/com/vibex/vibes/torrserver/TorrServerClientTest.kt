package com.vibex.vibes.torrserver

import okhttp3.Credentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
