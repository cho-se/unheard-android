package com.chose.unheard.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed encrypted credential storage using AndroidKeyStore AES-256-GCM.
 * Keeps Unheard tokens, YouTube Music session cookies and the user's AI key strictly local and encrypted.
 */
class SecureVault(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "unheard_secure_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "unheard_aes_gcm_master_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private const val KEY_UNHEARD_TOKEN = "unheard_token"
        private const val KEY_YTM_COOKIES = "ytm_cookies"
        private const val KEY_AI = "ai_key"
        private const val KEY_AI_LOGIN = "ai_login"
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(MASTER_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) {
            return existing.secretKey
        }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun putEncrypted(key: String, value: String?) {
        if (value.isNullOrBlank()) {
            prefs.edit().remove(key).apply()
            return
        }
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val ctB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            prefs.edit().putString(key, "$ivB64:$ctB64").apply()
        } catch (_: Exception) {
            prefs.edit().remove(key).apply()
        }
    }

    private fun getDecrypted(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        val sep = stored.indexOf(':')
        if (sep <= 0) return null
        return try {
            val iv = Base64.decode(stored.substring(0, sep), Base64.NO_WRAP)
            val ciphertext = Base64.decode(stored.substring(sep + 1), Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    var unheardToken: String?
        get() = getDecrypted(KEY_UNHEARD_TOKEN)
        set(value) = putEncrypted(KEY_UNHEARD_TOKEN, value)

    var ytmCookies: String?
        get() = getDecrypted(KEY_YTM_COOKIES)
        set(value) = putEncrypted(KEY_YTM_COOKIES, value)

    /** Key of the AI service the user connected. */
    var aiKey: String?
        get() = getDecrypted(KEY_AI)
        set(value) = putEncrypted(KEY_AI, value)

    /** Secrets of a login that is waiting in the browser. */
    var aiLogin: String?
        get() = getDecrypted(KEY_AI_LOGIN)
        set(value) = putEncrypted(KEY_AI_LOGIN, value)
}
