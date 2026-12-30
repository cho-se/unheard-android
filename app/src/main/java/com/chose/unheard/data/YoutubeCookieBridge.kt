package com.chose.unheard.data

import android.webkit.CookieManager

/**
 * Merges, sanitizes, and deduplicates authentication cookies across `https://music.youtube.com`
 * and `https://www.youtube.com` so `SAPISID`, `__Secure-3PAPISID`, `SID`, `HSID`, `SSID`,
 * and `APISID` are always clean (`key=value; key2=value2`) without newlines, broken quotes,
 * or empty values.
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
            val strippedControls = buildString(src.length) {
                for (ch in src) {
                    if (ch >= ' ' && ch != '\u007f') append(ch)
                }
            }
            for (segment in strippedControls.split(';')) {
                val trimmed = segment.trim()
                val eqIdx = trimmed.indexOf('=')
                if (eqIdx <= 0) continue
                val key = trimmed.substring(0, eqIdx).trim()
                var value = trimmed.substring(eqIdx + 1).trim()

                // Strip unbalanced/broken quotes
                if ((value.startsWith('"') && !value.endsWith('"')) ||
                    (!value.startsWith('"') && value.endsWith('"'))
                ) {
                    value = value.trim('"').trim()
                }

                val validKey = key.isNotEmpty() && key.none {
                    it.isWhitespace() || it == '"' || it == ',' || it == ';'
                }
                if (validKey && value.isNotEmpty()) {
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

        return mergeCookieStrings(fallbackCookies, yt, ytm)
    }

    fun getEffectiveCookies(vault: SecureVault): String? {
        val saved = vault.ytmCookies?.takeIf { it.isNotBlank() } ?: return null
        val sanitized = captureFromCookieManager(saved)
        if (sanitized.isNotBlank() && sanitized != saved) {
            vault.ytmCookies = sanitized
        }
        return sanitized.ifBlank { null }
    }
}
