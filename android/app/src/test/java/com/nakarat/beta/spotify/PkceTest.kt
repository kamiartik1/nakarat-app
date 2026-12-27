package com.nakarat.beta.spotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PkceTest {
    @Test
    fun rfc7636AppendixBChallenge() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            Pkce.challengeS256(verifier),
        )
    }

    @Test
    fun generatedVerifierIsValidAndChallengeMatches() {
        val verifier = Pkce.generateVerifier()
        assertTrue(Pkce.isValidVerifier(verifier))
        assertEquals(43, verifier.length)
        val challenge = Pkce.challengeS256(verifier)
        assertTrue(challenge.isNotBlank())
        assertTrue(!challenge.contains("="))
        assertTrue(!challenge.contains("+"))
        assertTrue(!challenge.contains("/"))
    }
}
