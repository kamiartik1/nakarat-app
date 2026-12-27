package com.nakarat.beta.qr

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ShortUrlResolverTest {
    private lateinit var server: MockWebServer
    private val trackId = "4cOdK2wGLETKBW3PvgPWqT"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun followsRedirectWithoutOpeningBrowser() {
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "https://open.spotify.com/track/$trackId?si=card"),
        )
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val resolver = ShortUrlResolver(client, extraAllowedHosts = setOf(server.hostName))
        assertEquals(trackId, resolver.resolveToTrackId(server.url("/Ab12").toString()))
    }

    @Test
    fun returnsNullWhenRedirectHasNoTrack() {
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", server.url("/gone").toString()),
        )
        server.enqueue(MockResponse().setResponseCode(404).setBody("missing"))
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val resolver = ShortUrlResolver(client, extraAllowedHosts = setOf(server.hostName))
        assertNull(resolver.resolveToTrackId(server.url("/missing").toString()))
    }

    @Test
    fun rejectsRedirectToForeignHost() {
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", "https://evil.example/landing"),
        )
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val resolver = ShortUrlResolver(client, extraAllowedHosts = setOf(server.hostName))
        assertNull(resolver.resolveToTrackId(server.url("/Ab12").toString()))
    }
}
