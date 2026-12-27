package com.nakarat.beta.qr

import java.net.URI

object QrTrackParser {
    private val trackIdRegex = Regex("^[A-Za-z0-9]{22}$")
    private val spotifyHosts = setOf(
        "open.spotify.com",
        "www.open.spotify.com",
        "play.spotify.com",
        "spotify.com",
        "www.spotify.com",
    )
    private val shortHosts = setOf(
        "nakarat.s.gy",
        "www.nakarat.s.gy",
        "spotify.link",
        "www.spotify.link",
        "spotify.app.link",
    )

    fun parseTrackId(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim()
        parseSpotifyUri(value)?.let { return it }
        parseSpotifyUrl(value)?.let { return it }
        return findEmbeddedTrackId(value)
    }

    fun isNakaratShortUrl(raw: String?): Boolean = isShortLink(raw)

    fun isShortLink(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            val uri = URI(raw.trim())
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            val path = uri.path.orEmpty()
            (scheme == "http" || scheme == "https") &&
                host in shortHosts &&
                path.isNotBlank() && path != "/"
        } catch (_: Exception) {
            false
        }
    }

    fun extractTrackIdFromRedirectLocation(location: String?, baseUrl: String? = null): String? {
        if (location.isNullOrBlank()) return null
        val resolved = resolveAgainst(baseUrl, location.trim())
        parseTrackId(resolved)?.let { return it }
        return parseTrackId(location.trim())
    }

    fun resolveAgainst(baseUrl: String?, location: String): String {
        val trimmed = location.trim()
        if (trimmed.startsWith("http://") ||
            trimmed.startsWith("https://") ||
            trimmed.startsWith("spotify:")
        ) {
            return trimmed
        }
        if (baseUrl.isNullOrBlank()) return trimmed
        return try {
            URI(baseUrl).resolve(trimmed).toString()
        } catch (_: Exception) {
            trimmed
        }
    }

    private fun parseSpotifyUri(value: String): String? {
        val marker = "spotify:track:"
        val index = value.indexOf(marker, ignoreCase = true)
        if (index < 0) return null
        val rest = value.substring(index + marker.length)
        val id = rest.substringBefore('?').substringBefore('#').substringBefore('/').substringBefore('&')
        return id.takeIf { trackIdRegex.matches(it) }
    }

    private fun parseSpotifyUrl(value: String): String? {
        val uri = try {
            URI(value)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in spotifyHosts) return null
        val segments = uri.path?.split('/')?.filter { it.isNotBlank() }.orEmpty()
        val trackIndex = segments.indexOfFirst { it.equals("track", ignoreCase = true) }
        if (trackIndex < 0 || trackIndex + 1 >= segments.size) return null
        val id = segments[trackIndex + 1].substringBefore('?')
        return id.takeIf { trackIdRegex.matches(it) }
    }

    private fun findEmbeddedTrackId(value: String): String? {
        val uriMatch = Regex(
            """spotify:track:([A-Za-z0-9]{22})""",
            RegexOption.IGNORE_CASE,
        ).find(value)
        if (uriMatch != null) return uriMatch.groupValues[1]

        val urlMatch = Regex(
            """https?://(?:open|play)\.spotify\.com/(?:intl-[A-Za-z]{2}/)?track/([A-Za-z0-9]{22})""",
            RegexOption.IGNORE_CASE,
        ).find(value)
        return urlMatch?.groupValues?.get(1)
    }
}
