package com.nakarat.beta.spotify

import android.net.Uri
import com.nakarat.beta.data.SPOTIFY_REDIRECT_URI
import com.nakarat.beta.data.SPOTIFY_SCOPES
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class TokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSec: Long,
)

class SpotifyAuthManager(
    private val client: OkHttpClient = defaultClient(),
) {
    fun buildAuthorizeUrl(clientId: String, challenge: String): String {
        return Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", SPOTIFY_REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("scope", SPOTIFY_SCOPES)
            .build()
            .toString()
    }

    fun exchangeCode(clientId: String, code: String, verifier: String): TokenResponse {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", SPOTIFY_REDIRECT_URI)
            .add("client_id", clientId)
            .add("code_verifier", verifier)
            .build()
        return postToken(body)
    }

    fun refresh(clientId: String, refreshToken: String): TokenResponse {
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .add("client_id", clientId)
            .build()
        return postToken(body, fallbackRefresh = refreshToken)
    }

    fun fetchDisplayName(accessToken: String): String? {
        val request = Request.Builder()
            .url("https://api.spotify.com/v1/me")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val json = JSONObject(response.body?.string().orEmpty())
            return json.optString("display_name").takeIf { it.isNotBlank() }
        }
    }

    private fun postToken(body: FormBody, fallbackRefresh: String = ""): TokenResponse {
        val request = Request.Builder()
            .url("https://accounts.spotify.com/api/token")
            .post(body)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Spotify token error ${response.code}: $raw")
            }
            val json = JSONObject(raw)
            return TokenResponse(
                accessToken = json.getString("access_token"),
                refreshToken = json.optString("refresh_token").ifBlank { fallbackRefresh },
                expiresInSec = json.optLong("expires_in", 3600L),
            )
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
