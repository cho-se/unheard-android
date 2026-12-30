package com.chose.unheard.playback

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebSettings
import android.webkit.WebView
import com.chose.unheard.core.CoreException
import com.chose.unheard.core.JsEvaluator
import com.chose.unheard.core.registerJsEvaluator
import org.json.JSONTokener
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Ultra-lightweight, completely offline V8 evaluator (`about:blank` with `blockNetworkLoads = true`)
 * used by `unheard-core` (`yt-dlp/ejs`) ONLY when an authenticated `TVHTML5` or `WEB_REMIX` stream
 * requires `signatureCipher` / `n`-parameter deciphering.
 *
 * Keeps the cached `~5 KB` preprocessed solver function warm during active resolves and automatically
 * destroys the WebView after 60 seconds of inactivity to keep RAM minimal on Moto G04s.
 */
class V8JsChallengeEvaluator(context: Context) : JsEvaluator {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null

    private val idleCleanupRunnable = Runnable {
        releaseWebViewOnMain()
    }

    companion object {
        private const val IDLE_RELEASE_MS = 60_000L
        private const val EVAL_TIMEOUT_SEC = 10L

        fun install(context: Context) {
            runCatching {
                registerJsEvaluator(V8JsChallengeEvaluator(context))
            }
        }
    }

    override fun evalJs(script: String): String {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw CoreException.Parse("evalJs must not block the UI thread")
        }

        val latch = CountDownLatch(1)
        val outputRef = AtomicReference<String?>(null)
        val errorRef = AtomicReference<Throwable?>(null)

        mainHandler.post {
            mainHandler.removeCallbacks(idleCleanupRunnable)
            try {
                val wv = getOrCreateWebViewOnMain()
                wv.evaluateJavascript(script) { raw ->
                    outputRef.set(unwrapJsStringResult(raw))
                    mainHandler.postDelayed(idleCleanupRunnable, IDLE_RELEASE_MS)
                    latch.countDown()
                }
            } catch (t: Throwable) {
                errorRef.set(t)
                latch.countDown()
            }
        }

        if (!latch.await(EVAL_TIMEOUT_SEC, TimeUnit.SECONDS)) {
            throw CoreException.Parse("V8 JS challenge evaluation timed out")
        }

        errorRef.get()?.let { err ->
            throw CoreException.Parse("V8 JS evaluation failed: ${err.message}")
        }

        return outputRef.get()
            ?: throw CoreException.Parse("V8 JS evaluation returned null")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebViewOnMain(): WebView {
        webView?.let { return it }
        return WebView(appContext).apply {
            settings.apply {
                javaScriptEnabled = true
                blockNetworkLoads = true
                blockNetworkImage = true
                loadsImagesAutomatically = false
                domStorageEnabled = false
                databaseEnabled = false
                cacheMode = WebSettings.LOAD_NO_CACHE
                allowFileAccess = false
                allowContentAccess = false
            }
            loadUrl("about:blank")
            webView = this
        }
    }

    private fun releaseWebViewOnMain() {
        val existing = webView ?: return
        webView = null
        runCatching {
            existing.stopLoading()
            existing.loadUrl("about:blank")
            existing.clearHistory()
            existing.destroy()
        }
    }

    /**
     * `WebView.evaluateJavascript` returns JSON-encoded literals (e.g. `"\"OK\""` or `"\"{\\\"type\\\":...}\""`).
     * Unwrap outer JSON string quotes so Rust receives the exact raw UTF-8 string.
     */
    private fun unwrapJsStringResult(raw: String?): String? {
        if (raw == null || raw == "null" || raw == "undefined") return null
        val trimmed = raw.trim()
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            val parsed = runCatching { JSONTokener(trimmed).nextValue() }.getOrNull()
            if (parsed is String) return parsed
        }
        return trimmed
    }
}
