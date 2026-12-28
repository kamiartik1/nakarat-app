package com.nakarat.beta.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrTrackParserTest {
    private val trackId = "4cOdK2wGLETKBW3PvgPWqT"

    @Test
    fun parsesOpenSpotifyTrackUrl() {
        assertEquals(trackId, QrTrackParser.parseTrackId("https://open.spotify.com/track/$trackId"))
    }

    @Test
    fun parsesOpenSpotifyTrackUrlWithQuery() {
        assertEquals(
            trackId,
            QrTrackParser.parseTrackId("https://open.spotify.com/track/$trackId?si=abc123"),
        )
    }

    @Test
    fun parsesIntlTrackUrl() {
        assertEquals(
            trackId,
            QrTrackParser.parseTrackId("https://open.spotify.com/intl-tr/track/$trackId?si=xyz"),
        )
    }

    @Test
    fun parsesSpotifyUri() {
        assertEquals(trackId, QrTrackParser.parseTrackId("spotify:track:$trackId"))
    }

    @Test
    fun rejectsInvalidUrls() {
        assertNull(QrTrackParser.parseTrackId("https://example.com/track/$trackId"))
        assertNull(QrTrackParser.parseTrackId("https://open.spotify.com/album/$trackId"))
        assertNull(QrTrackParser.parseTrackId("not a qr"))
        assertNull(QrTrackParser.parseTrackId(""))
        assertNull(QrTrackParser.parseTrackId(null))
    }

    @Test
    fun rejectsEmbeddedAndShortIds() {
        assertNull(QrTrackParser.parseTrackId("see spotify:track:$trackId please"))
        assertNull(QrTrackParser.parseTrackId("https://evil.example/redirect?u=https://open.spotify.com/track/$trackId"))
        assertNull(QrTrackParser.parseTrackId("track01xxxxxxxxxxxx"))
        assertNull(QrTrackParser.parseTrackId("spotify:track:track01xxxxxxxxxxxx"))
        assertNull(QrTrackParser.parseTrackId("https://open.spotify.com/track/track01xxxxxxxxxxxx"))
        assertFalse(QrTrackParser.isAllowedRedirect("https://evil.example/track/$trackId"))
        assertTrue(QrTrackParser.isAllowedRedirect("https://open.spotify.com/track/$trackId"))
        assertTrue(QrTrackParser.isAllowedRedirect("https://nakarat.s.gy/Ab12"))
    }

    @Test
    fun detectsNakaratShortUrl() {
        assertTrue(QrTrackParser.isNakaratShortUrl("https://nakarat.s.gy/Ab12"))
        assertTrue(QrTrackParser.isShortLink("https://spotify.link/abc123"))
        assertFalse(QrTrackParser.isNakaratShortUrl("https://open.spotify.com/track/$trackId"))
    }

    @Test
    fun extractsTrackIdFromRedirectLocation() {
        assertEquals(
            trackId,
            QrTrackParser.extractTrackIdFromRedirectLocation(
                "https://open.spotify.com/intl-tr/track/$trackId?si=fromshort",
                "https://nakarat.s.gy/Ab12",
            ),
        )
        assertEquals(
            trackId,
            QrTrackParser.extractTrackIdFromRedirectLocation(
                "/track/$trackId",
                "https://open.spotify.com",
            ),
        )
    }
}
