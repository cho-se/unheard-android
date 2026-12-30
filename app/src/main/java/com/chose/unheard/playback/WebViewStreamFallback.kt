package com.chose.unheard.playback

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.chose.unheard.core.AudioCodec
import com.chose.unheard.core.StreamInfo
import com.chose.unheard.data.SecureVault
import com.chose.unheard.data.YoutubeCookieBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream

/**
 * Lightweight invisible off-screen WebView stream resolver (anti-BotGuard / PO Token fallback).
 * Executes YouTube's official JS in the user's real session when pure-HTTP InnerTube clients
 * hit carrier-IP `LOGIN_REQUIRED` or `SIGNATURE_CIPHER`, intercepts the direct `googlevideo.com`
 * audio URL immediately without playing video or ads, caches it in RAM, and frees the WebView
 * after 45s idle to protect RAM on low-end devices (Moto G04s).
 */
object WebViewStreamFallback {

    private const val RESOLVE_TIMEOUT_MS = 6_000L
    private const val IDLE_DESTROY_MS = 45_000L

    private val resolveMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var sharedWebView: WebView? = null
    private var cachedUserAgent: String = ""
    private var activeCapture: ActiveCapture? = null
    private var idleCleanupJob: Job? = null

    private class ActiveCapture(
        val videoId: String,
        val userAgent: String,
        val deferred: CompletableDeferred<StreamInfo>,
    )

    private class JsPlayerBridge {
        @JavascriptInterface
        fun onDirectAudio(url: String?, mimeType: String?, bitrate: Int) {
            val rawUrl = url?.trim().orEmpty()
            if (!rawUrl.startsWith("https://") || !rawUrl.contains("googlevideo.com/videoplayback")) {
                return
            }
            completeCaptureFromUrl(rawUrl, mimeType, bitrate.coerceAtLeast(128_000))
        }
    }

    private fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    private fun stripMseChunkParams(rawUrl: String): String {
        return runCatching {
            val parsed = Uri.parse(rawUrl)
            val blockedParams = setOf("range", "rn", "rbuf", "ump", "srfvp")
            val builder = parsed.buildUpon().clearQuery()
            for (name in parsed.queryParameterNames) {
                if (name.lowercase() in blockedParams) continue
                for (v in parsed.getQueryParameters(name)) {
                    builder.appendQueryParameter(name, v)
                }
            }
            builder.build().toString()
        }.getOrDefault(rawUrl)
    }

    private fun extractExpireUnix(url: String): ULong {
        val nowUnix = (System.currentTimeMillis() / 1000L).toULong()
        return runCatching {
            Uri.parse(url).getQueryParameter("expire")?.toULongOrNull()
        }.getOrNull() ?: (nowUnix + 18_000u)
    }

    private fun completeCaptureFromUrl(
        rawUrl: String,
        rawMimeHint: String? = null,
        bitrateHint: Int = 136_000,
    ) {
        val capture = activeCapture ?: return
        if (capture.deferred.isCompleted) return

        val cleanedUrl = stripMseChunkParams(rawUrl)
        val parsedUri = runCatching { Uri.parse(cleanedUrl) }.getOrNull()
        val queryMime = parsedUri?.getQueryParameter("mime").orEmpty()
        val effectiveMimeRaw = rawMimeHint?.takeIf { it.isNotBlank() } ?: queryMime
        val cleanMime = when {
            effectiveMimeRaw.contains("webm", ignoreCase = true) -> "audio/webm"
            effectiveMimeRaw.contains("mp4", ignoreCase = true) -> "audio/mp4"
            else -> "audio/webm"
        }
        val codec = if (cleanMime == "audio/mp4") AudioCodec.AAC else AudioCodec.OPUS

        val info = StreamInfo(
            videoId = capture.videoId,
            url = cleanedUrl,
            userAgent = capture.userAgent,
            mimeType = cleanMime,
            codec = codec,
            bitrate = bitrateHint.toUInt(),
            sampleRateHz = 48_000u,
            contentLength = parsedUri?.getQueryParameter("clen")?.toULongOrNull(),
            expiresAtUnix = extractExpireUnix(cleanedUrl),
            loudnessDb = null,
            clientUsed = "WEBVIEW_SESSION",
            playabilityStatus = "OK"
        )

        if (capture.deferred.complete(info)) {
            mainHandler.post {
                runCatching {
                    sharedWebView?.stopLoading()
                    sharedWebView?.loadUrl("about:blank")
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebViewOnMain(appContext: Context, vault: SecureVault): WebView {
        sharedWebView?.let { return it }

        val wv = WebView(appContext).apply {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)

            // Ensure any encrypted vault cookies are seeded into CookieManager for both domains
            val savedCookies = YoutubeCookieBridge.getEffectiveCookies(vault)
            if (!savedCookies.isNullOrBlank()) {
                for (pair in savedCookies.split(';')) {
                    val trimmed = pair.trim()
                    if (trimmed.contains('=')) {
                        cm.setCookie("https://music.youtube.com", "$trimmed; Domain=.youtube.com; Path=/; Secure")
                        cm.setCookie("https://www.youtube.com", "$trimmed; Domain=.youtube.com; Path=/; Secure")
                    }
                }
                runCatching { cm.flush() }
            }

            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.blockNetworkImage = true
            settings.loadsImagesAutomatically = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            val cleanUa = settings.userAgentString.replace("; wv", "")
            settings.userAgentString = cleanUa
            cachedUserAgent = cleanUa

            addJavascriptInterface(JsPlayerBridge(), "UnheardBridge")

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString() ?: return null
                    val lower = reqUrl.lowercase()

                    // Immediately capture direct audio stream from googlevideo.com & block download
                    if (lower.contains("googlevideo.com/videoplayback") &&
                        (lower.contains("mime=audio") || lower.contains("mime%3daudio"))
                    ) {
                        completeCaptureFromUrl(reqUrl)
                        return emptyResponse()
                    }

                    // Block ads, telemetry, video streams, fonts, and images to minimize RAM & CPU
                    if (lower.contains("googlevideo.com/videoplayback") &&
                        (lower.contains("mime=video") || lower.contains("mime%3dvideo"))
                    ) {
                        return emptyResponse()
                    }
                    if (lower.contains("doubleclick.net") ||
                        lower.contains("googlesyndication.com") ||
                        lower.contains("googleadservices.com") ||
                        lower.contains("/api/stats/") ||
                        lower.contains("/ptracking") ||
                        lower.endsWith(".woff2") ||
                        lower.endsWith(".ttf") ||
                        lower.endsWith(".jpg") ||
                        lower.endsWith(".webp") ||
                        lower.endsWith(".png")
                    ) {
                        return emptyResponse()
                    }
                    return null
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url == null || url == "about:blank") return
                    // 1) Extract direct adaptiveFormats audio URL if already unencrypted in ytInitialPlayerResponse
                    // 2) Otherwise mute media elements & trigger silent MSE start so googlevideo request fires
                    val js = """
                        (function() {
                            try {
                                var pr = window.ytInitialPlayerResponse;
                                var fmts = pr && pr.streamingData && pr.streamingData.adaptiveFormats;
                                if (Array.isArray(fmts)) {
                                    var best = null;
                                    for (var i = 0; i < fmts.length; i++) {
                                        var f = fmts[i];
                                        if (f && f.url && f.mimeType && f.mimeType.indexOf('audio/') === 0) {
                                            if (!best || (f.bitrate || 0) > (best.bitrate || 0)) best = f;
                                        }
                                    }
                                    if (best && best.url) {
                                        UnheardBridge.onDirectAudio(best.url, best.mimeType, best.bitrate || 128000);
                                        return;
                                    }
                                }
                                var silenceAndKick = function() {
                                    var els = document.querySelectorAll('video, audio');
                                    for (var j = 0; j < els.length; j++) {
                                        els[j].muted = true;
                                        els[j].volume = 0;
                                        var p = els[j].play();
                                        if (p && p.catch) p.catch(function(){});
                                    }
                                };
                                silenceAndKick();
                                setTimeout(silenceAndKick, 350);
                                setTimeout(silenceAndKick, 900);
                            } catch (e) {}
                        })();
                    """.trimIndent()
                    view?.evaluateJavascript(js, null)
                }
            }
        }
        sharedWebView = wv
        return wv
    }

    private fun scheduleIdleDestroy() {
        idleCleanupJob?.cancel()
        idleCleanupJob = mainScope.launch {
            delay(IDLE_DESTROY_MS)
            if (!resolveMutex.isLocked) {
                destroyOnMain()
            }
        }
    }

    private fun destroyOnMain() {
        runCatching {
            sharedWebView?.apply {
                stopLoading()
                loadUrl("about:blank")
                removeAllViews()
                destroy()
            }
        }
        sharedWebView = null
    }

    suspend fun resolve(
        context: Context,
        vault: SecureVault,
        videoId: String,
    ): StreamInfo? = resolveMutex.withLock {
        idleCleanupJob?.cancel()
        val appCtx = context.applicationContext
        val deferred = CompletableDeferred<StreamInfo>()

        try {
            withContext(Dispatchers.Main) {
                val wv = getOrCreateWebViewOnMain(appCtx, vault)
                activeCapture = ActiveCapture(
                    videoId = videoId,
                    userAgent = cachedUserAgent,
                    deferred = deferred
                )
                wv.stopLoading()
                wv.loadUrl("https://music.youtube.com/watch?v=$videoId")
            }

            val captured = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                deferred.await()
            }

            if (captured != null) {
                StreamResolverCache.cacheExternal(captured)
            }
            captured
        } finally {
            activeCapture = null
            withContext(Dispatchers.Main) {
                runCatching {
                    sharedWebView?.stopLoading()
                    sharedWebView?.loadUrl("about:blank")
                }
                scheduleIdleDestroy()
            }
        }
    }
}
