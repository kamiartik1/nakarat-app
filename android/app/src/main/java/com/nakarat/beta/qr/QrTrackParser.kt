package com.nakarat.beta.qr

import java.net.URI

object QrTrackParser {
    private val trackIdRegex = Regex("^[A-Za-z0-9]{22}$")
    private val intlPrefix = Regex("^intl-[a-z]{2}$")
    val spotifyHosts = setOf(
        "open.spotify.com",
        "www.open.spotify.com",
        "play.spotify.com",
        "spotify.com",
        "www.spotify.com",
    )
    val shortHosts = setOf(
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
        return parseSpotifyUrl(value)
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

    fun isSpotifyHost(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            val uri = URI(raw.trim())
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            (scheme == "http" || scheme == "https") && host in spotifyHosts
        } catch (_: Exception) {
            false
        }
    }

    fun isAllowedRedirect(raw: String?, extraHosts: Set<String> = emptySet()): Boolean {
        if (raw.isNullOrBlank()) return false
        val value = raw.trim()
        if (parseTrackId(value) != null || isShortLink(value) || isSpotifyHost(value)) return true
        return try {
            val uri = URI(value)
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            (scheme == "http" || scheme == "https") && host in extraHosts
        } catch (_: Exception) {
            false
        }
    }

    fun extractTrackIdFromRedirectLocation(location: String?, baseUrl: String? = null): String? {
        if (location.isNullOrBlank()) return null
        val resolved = resolveAgainst(baseUrl, location.trim())
        return parseTrackId(resolved)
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
        val prefix = "spotify:track:"
        if (!value.startsWith(prefix, ignoreCase = true)) return null
        val rest = value.substring(prefix.length)
        val id = rest.substringBefore('?').substringBefore('#')
        if (id.contains('/') || id.contains('&')) return null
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
        val id = when {
            segments.size >= 2 && segments[0].equals("track", ignoreCase = true) -> segments[1]
            segments.size >= 3 &&
                intlPrefix.matches(segments[0].lowercase()) &&
                segments[1].equals("track", ignoreCase = true) -> segments[2]
            else -> return null
        }
        return id.takeIf { trackIdRegex.matches(it) }
    }
}
