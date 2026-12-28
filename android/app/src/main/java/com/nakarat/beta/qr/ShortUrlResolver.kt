package com.nakarat.beta.qr

import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit

class ShortUrlResolver(
    private val client: OkHttpClient = defaultClient(),
    private val extraAllowedHosts: Set<String> = emptySet(),
) {
    fun resolveToTrackId(rawUrl: String): String? {
        var current = rawUrl.trim()
        QrTrackParser.parseTrackId(current)?.let { return it }
        if (!QrTrackParser.isShortLink(current) && !QrTrackParser.isAllowedRedirect(current, extraAllowedHosts)) {
            return null
        }

        repeat(MAX_HOPS) {
            val request = Request.Builder()
                .url(current)
                .get()
                .header("User-Agent", "NakaratBeta/0.1")
                .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                .build()

            client.newCall(request).execute().use { response ->
                val location = response.header("Location")
                if (response.code in 300..399) {
                    if (location.isNullOrBlank()) return null
                    val resolved = QrTrackParser.resolveAgainst(current, location)
                    if (!QrTrackParser.isAllowedRedirect(resolved, extraAllowedHosts)) return null
                    QrTrackParser.parseTrackId(resolved)?.let { return it }
                    current = resolved
                    return@repeat
                }

                val finalUrl = response.request.url.toString()
                if (QrTrackParser.isAllowedRedirect(finalUrl, extraAllowedHosts)) {
                    QrTrackParser.parseTrackId(finalUrl)?.let { return it }
                }
                return null
            }
        }
        return QrTrackParser.parseTrackId(current)
    }

    companion object {
        private const val MAX_HOPS = 10

        fun hostOf(url: String): String? = runCatching { URI(url).host?.lowercase() }.getOrNull()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }
}
