package com.nakarat.beta.spotify

import com.nakarat.beta.data.PlaybackSnapshot
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class PlayerResult {
    data object Ok : PlayerResult()
    data object NoDevice : PlayerResult()
    data object Unauthorized : PlayerResult()
    data object PremiumRequired : PlayerResult()
    data class Error(val code: Int, val message: String) : PlayerResult()
}

class SpotifyPlayer(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build(),
) {
    fun playTrack(accessToken: String, trackId: String): PlayerResult {
        val body = JSONObject()
            .put("uris", org.json.JSONArray().put("spotify:track:$trackId"))
            .toString()
        val first = put(accessToken, "https://api.spotify.com/v1/me/player/play", body)
        if (first != PlayerResult.NoDevice) return first
        val deviceId = pickDeviceId(accessToken) ?: return PlayerResult.NoDevice
        return put(
            accessToken,
            "https://api.spotify.com/v1/me/player/play?device_id=$deviceId",
            body,
        )
    }

    fun pause(accessToken: String): PlayerResult =
        put(accessToken, "https://api.spotify.com/v1/me/player/pause", "")

    fun resume(accessToken: String): PlayerResult {
        val first = put(accessToken, "https://api.spotify.com/v1/me/player/play", "")
        if (first != PlayerResult.NoDevice) return first
        val deviceId = pickDeviceId(accessToken) ?: return PlayerResult.NoDevice
        return put(
            accessToken,
            "https://api.spotify.com/v1/me/player/play?device_id=$deviceId",
            "",
        )
    }

    fun restart(accessToken: String): PlayerResult {
        val seek = put(accessToken, "https://api.spotify.com/v1/me/player/seek?position_ms=0", "")
        if (seek is PlayerResult.Error && seek.code == 404) {
            // Seek can 404 if nothing is loaded; caller will play again.
            return seek
        }
        val snapshot = currentlyPlaying(accessToken)
        return if (snapshot?.isPlaying == true) PlayerResult.Ok else resume(accessToken)
    }

    fun currentlyPlaying(accessToken: String): PlaybackSnapshot? {
        val request = Request.Builder()
            .url("https://api.spotify.com/v1/me/player/currently-playing")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 204 || !response.isSuccessful) return null
            val json = JSONObject(response.body?.string().orEmpty())
            val item = json.optJSONObject("item")
            return PlaybackSnapshot(
                isPlaying = json.optBoolean("is_playing", false),
                progressMs = json.optLong("progress_ms", 0L),
                durationMs = item?.optLong("duration_ms", 0L) ?: 0L,
            )
        }
    }

    private fun pickDeviceId(accessToken: String): String? {
        val request = Request.Builder()
            .url("https://api.spotify.com/v1/me/player/devices")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val devices = JSONObject(response.body?.string().orEmpty()).optJSONArray("devices")
                ?: return null
            var fallback: String? = null
            for (i in 0 until devices.length()) {
                val device = devices.getJSONObject(i)
                val id = device.optString("id")
                if (id.isBlank()) continue
                if (fallback == null) fallback = id
                val type = device.optString("type")
                if (type.equals("Smartphone", ignoreCase = true)) return id
            }
            return fallback
        }
    }

    private fun put(accessToken: String, url: String, jsonBody: String): PlayerResult {
        val media = "application/json; charset=utf-8".toMediaType()
        val body = jsonBody.toRequestBody(media)
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .put(body)
            .build()
        client.newCall(request).execute().use { response ->
            return when (response.code) {
                200, 202, 204 -> PlayerResult.Ok
                401 -> PlayerResult.Unauthorized
                403 -> PlayerResult.PremiumRequired
                404 -> PlayerResult.NoDevice
                else -> PlayerResult.Error(response.code, response.body?.string().orEmpty())
            }
        }
    }
}
