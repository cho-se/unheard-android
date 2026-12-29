package com.chose.unheard.data

import android.net.Uri
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

object PkceHelper {

    const val CALLBACK_URI = "unheard://openrouter-callback"

    data class PkceSession(
        val codeVerifier: String,
        val codeChallenge: String,
        val authUrl: String,
    )

    fun createOpenRouterSession(): PkceSession {
        val randomBytes = ByteArray(32)
        SecureRandom().nextBytes(randomBytes)
        val verifier = Base64.encodeToString(
            randomBytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(StandardCharsets.US_ASCII))
        val challenge = Base64.encodeToString(
            digest,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )

        val url = Uri.parse("https://openrouter.ai/auth")
            .buildUpon()
            .appendQueryParameter("callback_url", CALLBACK_URI)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
            .toString()

        return PkceSession(
            codeVerifier = verifier,
            codeChallenge = challenge,
            authUrl = url,
        )
    }
}
