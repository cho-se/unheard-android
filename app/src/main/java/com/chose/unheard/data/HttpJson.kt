package com.chose.unheard.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal class HttpStatusException(val code: Int, val body: String) : IOException("HTTP $code")

/** One blocking request with a JSON body and a text answer. Call it from a background thread. */
internal object HttpJson {
    private const val MAX_RESPONSE_CHARS = 2_000_000

    fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        readTimeoutMs: Int = 20_000,
    ): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 12_000
            connection.readTimeout = readTimeoutMs
            // The headers can carry a key, which must not follow a redirect to another host.
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { reader ->
                val out = StringBuilder()
                val chunk = CharArray(8_192)
                while (true) {
                    val n = reader.read(chunk)
                    if (n < 0) break
                    out.append(chunk, 0, n)
                    if (out.length > MAX_RESPONSE_CHARS) throw IOException("Response too large")
                }
                out.toString()
            }.orEmpty()
            if (code !in 200..299) throw HttpStatusException(code, text)
            return text
        } finally {
            connection.disconnect()
        }
    }
}
