package com.nakarat.beta.qr

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class ShortUrlResolver(
    private val client: OkHttpClient = defaultClient(),
) {
    fun resolveToTrackId(rawUrl: String): String? {
        var current = rawUrl.trim()
        QrTrackParser.parseTrackId(current)?.let { return it }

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
                    QrTrackParser.extractTrackIdFromRedirectLocation(location, current)?.let { return it }
                    current = QrTrackParser.resolveAgainst(current, location)
                    QrTrackParser.parseTrackId(current)?.let { return it }
                    return@repeat
                }

                QrTrackParser.parseTrackId(response.request.url.toString())?.let { return it }
                if (!location.isNullOrBlank()) {
                    QrTrackParser.extractTrackIdFromRedirectLocation(location, current)?.let { return it }
                }
                val body = response.body?.string().orEmpty()
                QrTrackParser.parseTrackId(body)?.let { return it }
                return null
            }
        }
        return QrTrackParser.parseTrackId(current)
    }

    companion object {
        private const val MAX_HOPS = 10

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }
}
