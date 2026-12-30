package com.chose.unheard.data

import android.webkit.CookieManager

/**
 * Merges and deduplicates authentication cookies across `https://music.youtube.com`
 * and `https://www.youtube.com` so `SAPISID`, `__Secure-3PAPISID`, `SID`, `HSID`,
 * `SSID`, and `APISID` are always complete for InnerTube `SAPISIDHASH` requests.
 */
object YoutubeCookieBridge {

    fun hasAuthTokens(cookies: String?): Boolean {
        if (cookies.isNullOrBlank()) return false
        return cookies.contains("SAPISID=") ||
            cookies.contains("__Secure-3PAPISID=") ||
            cookies.contains("__Secure-1PAPISID=")
    }

    fun mergeCookieStrings(vararg sources: String?): String {
        val merged = LinkedHashMap<String, String>()
        for (src in sources) {
            if (src.isNullOrBlank()) continue
            for (segment in src.split(';')) {
                val trimmed = segment.trim()
                val eqIdx = trimmed.indexOf('=')
                if (eqIdx <= 0) continue
                val key = trimmed.substring(0, eqIdx).trim()
                val value = trimmed.substring(eqIdx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    merged[key] = value
                }
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun captureFromCookieManager(fallbackCookies: String? = null): String {
        val ytm = runCatching {
            val cm = CookieManager.getInstance()
            cm.flush()
            cm.getCookie("https://music.youtube.com")
        }.getOrNull()

        val yt = runCatching {
            CookieManager.getInstance().getCookie("https://www.youtube.com")
        }.getOrNull()

        // Order ensures fresh www.youtube.com & music.youtube.com values win over older fallback
        return mergeCookieStrings(fallbackCookies, yt, ytm)
    }

    fun getEffectiveCookies(vault: SecureVault): String? {
        val saved = vault.ytmCookies?.takeIf { it.isNotBlank() } ?: return null
        val enriched = captureFromCookieManager(saved)
        if (enriched.isNotBlank() && enriched.length > saved.length) {
            vault.ytmCookies = enriched
        }
        return enriched.ifBlank { saved }
    }
}
