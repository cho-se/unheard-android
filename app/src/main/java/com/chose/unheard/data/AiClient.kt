package com.chose.unheard.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

enum class AiProvider(val displayName: String, val defaultModel: String) {
    GEMINI("Google AI Studio", "gemini-flash-latest"),

    /** Picks one of the free models on each request, so a new account works without credits. */
    OPENROUTER("OpenRouter", "openrouter/free"),
}

enum class AiProblem { BAD_KEY, NO_CREDIT, TOO_MANY_REQUESTS, UNKNOWN_MODEL, OFFLINE, BAD_ANSWER }

class AiException(val problem: AiProblem) : Exception(problem.name)

/** Talks to the AI the user connected, with the user's own key. Every call blocks. */
internal object AiClient {
    private const val GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta"
    private const val GEMINI_BACKUP_MODEL = "gemini-3.5-flash-lite"
    private const val OPENROUTER_BASE = "https://openrouter.ai/api/v1"

    /** Web page that hands the login over to the app, since OpenRouter returns to an https address. */
    private const val OPENROUTER_CALLBACK = "https://cho-se.github.io/unheard/openrouter/"
    private const val ANSWER_TIMEOUT_MS = 90_000

    /** Fails with [AiException] when the key does not work. */
    fun checkKey(provider: AiProvider, key: String) = translated {
        when (provider) {
            AiProvider.GEMINI ->
                HttpJson.request("GET", "$GEMINI_BASE/models?pageSize=1", mapOf("x-goog-api-key" to key))
            AiProvider.OPENROUTER ->
                HttpJson.request("GET", "$OPENROUTER_BASE/key", mapOf("Authorization" to "Bearer $key"))
        }
        Unit
    }

    /** Asks for one JSON object and returns it. */
    fun askForJson(provider: AiProvider, key: String, model: String, instructions: String, input: String): JSONObject =
        translated {
            val answer = when (provider) {
                AiProvider.OPENROUTER -> askOpenRouter(key, model, instructions, input)
                AiProvider.GEMINI -> try {
                    askGemini(key, model, instructions, input)
                } catch (e: HttpStatusException) {
                    // Each model has its own free quota, and the default one is the busiest.
                    if (model != AiProvider.GEMINI.defaultModel || e.code !in listOf(404, 429, 503)) throw e
                    askGemini(key, GEMINI_BACKUP_MODEL, instructions, input)
                }
            }
            val from = answer.indexOf('{')
            val until = answer.lastIndexOf('}')
            if (from < 0 || until <= from) throw AiException(AiProblem.BAD_ANSWER)
            JSONObject(answer.substring(from, until + 1))
        }

    private fun askGemini(key: String, model: String, instructions: String, input: String): String {
        fun text(value: String) = JSONArray().put(JSONObject().put("text", value))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", text(instructions)))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", text(input))))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val name = URLEncoder.encode(model.removePrefix("models/"), "UTF-8")
        val raw = HttpJson.request(
            "POST", "$GEMINI_BASE/models/$name:generateContent",
            mapOf("x-goog-api-key" to key), body.toString(), ANSWER_TIMEOUT_MS
        )
        val parts = JSONObject(raw).optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts") ?: throw AiException(AiProblem.BAD_ANSWER)
        return (0 until parts.length()).mapNotNull { parts.optJSONObject(it) }
            .filterNot { it.optBoolean("thought") }
            .joinToString("") { it.optString("text") }
    }

    private fun askOpenRouter(key: String, model: String, instructions: String, input: String): String {
        fun message(role: String, content: String) = JSONObject().put("role", role).put("content", content)
        val body = JSONObject()
            .put("model", model)
            .put("messages", JSONArray().put(message("system", instructions)).put(message("user", input)))
            .put("response_format", JSONObject().put("type", "json_object"))
        val raw = HttpJson.request(
            "POST", "$OPENROUTER_BASE/chat/completions",
            mapOf("Authorization" to "Bearer $key"), body.toString(), ANSWER_TIMEOUT_MS
        )
        val json = JSONObject(raw)
        // A provider can fail after OpenRouter has already answered 200.
        json.optJSONObject("error")?.let { throw HttpStatusException(it.optInt("code", 500), it.toString()) }
        return json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
    }

    private inline fun <T> translated(block: () -> T): T = try {
        block()
    } catch (e: HttpStatusException) {
        throw AiException(
            when {
                e.code == 401 || e.code == 403 || e.body.contains("API_KEY_INVALID") -> AiProblem.BAD_KEY
                e.code == 402 -> AiProblem.NO_CREDIT
                e.code == 429 -> AiProblem.TOO_MANY_REQUESTS
                e.code == 404 || e.body.contains("not a valid model") -> AiProblem.UNKNOWN_MODEL
                else -> AiProblem.BAD_ANSWER
            }
        )
    } catch (_: IOException) {
        throw AiException(AiProblem.OFFLINE)
    } catch (_: JSONException) {
        throw AiException(AiProblem.BAD_ANSWER)
    }

    // ------------------------------------------------------------------------
    // OpenRouter login (OAuth with PKCE)
    // ------------------------------------------------------------------------

    private const val URL_SAFE = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP

    fun randomSecret(): String =
        Base64.encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) }, URL_SAFE)

    /** The page suggests a limit of 5 dollars for the new key. The user can change it there. */
    fun openRouterLoginUrl(verifier: String, state: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.encodeToString(digest, URL_SAFE)
        return "https://openrouter.ai/auth?callback_url=" + URLEncoder.encode(OPENROUTER_CALLBACK, "UTF-8") +
            "&code_challenge=$challenge&code_challenge_method=S256&state=$state&limit=5"
    }

    fun exchangeOpenRouterCode(code: String, verifier: String): String = translated {
        val body = JSONObject().put("code", code).put("code_verifier", verifier).put("code_challenge_method", "S256")
        val raw = HttpJson.request("POST", "$OPENROUTER_BASE/auth/keys", body = body.toString())
        JSONObject(raw).optString("key").ifBlank { throw AiException(AiProblem.BAD_ANSWER) }
    }
}
