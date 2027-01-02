package com.chose.unheard.data

import androidx.compose.runtime.Immutable
import org.json.JSONObject

enum class ThemeStatus { PENDING, APPROVED, REJECTED }

/** A theme on the Unheard server. Only approved ones are public. */
@Immutable
data class SharedTheme(val id: String, val author: String, val status: ThemeStatus, val theme: CustomTheme)

/** Theme routes of the Unheard API. Every call blocks. */
internal object ThemesApi {
    private const val BASE = "https://unheard-api.chose-idgf.workers.dev/api"

    private fun auth(token: String) = mapOf("Authorization" to "Bearer $token")

    private fun readList(raw: String): List<SharedTheme> {
        val array = JSONObject(raw).optJSONArray("themes") ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val theme = item.optJSONObject("theme")?.let(CustomTheme::fromJson) ?: return@mapNotNull null
            SharedTheme(
                id = item.optString("id"),
                author = item.optString("author"),
                status = when (item.optString("status")) {
                    "approved" -> ThemeStatus.APPROVED
                    "rejected" -> ThemeStatus.REJECTED
                    else -> ThemeStatus.PENDING
                },
                theme = theme,
            )
        }
    }

    fun approved(): List<SharedTheme> = readList(HttpJson.request("GET", "$BASE/themes"))

    fun mine(token: String): List<SharedTheme> = readList(HttpJson.request("GET", "$BASE/themes/mine", auth(token)))

    fun pending(token: String): List<SharedTheme> = readList(HttpJson.request("GET", "$BASE/themes/pending", auth(token)))

    fun submit(token: String, theme: CustomTheme) {
        HttpJson.request("POST", "$BASE/themes", auth(token), theme.toJsonObject().toString())
    }

    fun review(token: String, id: String, approve: Boolean) {
        HttpJson.request("POST", "$BASE/themes/$id/review", auth(token), JSONObject().put("approve", approve).toString())
    }

    fun delete(token: String, id: String) {
        HttpJson.request("DELETE", "$BASE/themes/$id", auth(token))
    }

    /** Whether this account reviews the themes other people send. */
    fun isReviewer(token: String): Boolean =
        JSONObject(HttpJson.request("POST", "$BASE/auth/verify", auth(token), "{}")).optBoolean("is_admin", false)
}
