package com.nakarat.beta.spotify

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

object Pkce {
    private const val VERIFIER_BYTES = 32
    private val unreserved = Regex("^[A-Za-z0-9\\-._~]{43,128}$")

    fun generateVerifier(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(VERIFIER_BYTES)
        random.nextBytes(bytes)
        return base64Url(bytes)
    }

    fun challengeS256(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64Url(digest)
    }

    fun isValidVerifier(verifier: String): Boolean = unreserved.matches(verifier)

    fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
