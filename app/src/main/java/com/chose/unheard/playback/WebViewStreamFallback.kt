package com.chose.unheard.playback

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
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
import java.lang.ref.WeakReference

/**
 * Invisible 1dp x 1dp (`alpha = 0f`) WebView stream resolver attached to the active Activity
 * hierarchy so Chromium executes BotGuard JS and media initialization without detached-window
 * throttling on Android 14 / Moto G04s.
 *
 * Loads lightweight `https://m.youtube.com/watch?v={videoId}` (15s timeout on 4G), aggressively
 * blocks images/fonts/third-party CSS/ads, extracts `hlsManifestUrl` or direct audio from
 * `ytInitialPlayerResponse.streamingData` AND intercepts `googlevideo.com/videoplayback`
 * (`mime=audio`), stopping the WebView immediately upon capture.
 */
object WebViewStreamFallback {

    private const val RESOLVE_TIMEOUT_MS = 15_000L
    private const val IDLE_DESTROY_MS = 45_000L

    private val resolveMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var hostActivityRef: WeakReference<Activity>? = null

    private var sharedWebView: WebView? = null
    private var cachedUserAgent: String = ""
    private var activeCapture: ActiveCapture? = null
    private var idleCleanupJob: Job? = null

    fun attachHostActivity(activity: Activity) {
        hostActivityRef = WeakReference(activity)
        mainHandler.post {
            sharedWebView?.let { wv ->
                ensureAttachedToActivityWindow(wv, activity)
            }
        }
    }

    fun detachHostActivity(activity: Activity) {
        val current = hostActivityRef?.get()
        if (current === activity) {
            hostActivityRef = null
            mainHandler.post {
                destroyOnMain()
            }
        }
    }

    private class ActiveCapture(
        val videoId: String,
        val userAgent: String,
        val deferred: CompletableDeferred<StreamInfo>,
    )

    private class JsPlayerBridge {
        @JavascriptInterface
        fun onStreamFound(url: String?, mimeType: String?, bitrate: Int, isHls: Boolean) {
            val rawUrl = url?.trim().orEmpty()
            if (!rawUrl.startsWith("https://")) return
            if (!isHls && !rawUrl.contains("googlevideo.com/videoplayback")) return
            completeCaptureFromUrl(
                rawUrl = rawUrl,
                rawMimeHint = mimeType,
                bitrateHint = bitrate.coerceAtLeast(128_000),
                isHls = isHls
            )
        }
    }

    private fun emptyResponse(mime: String = "text/plain"): WebResourceResponse =
        WebResourceResponse(mime, "utf-8", ByteArrayInputStream(ByteArray(0)))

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
        val queryExpire = runCatching {
            Uri.parse(url).getQueryParameter("expire")?.toULongOrNull()
        }.getOrNull()
        if (queryExpire != null) return queryExpire

        val pathMatch = Regex("/expire/(\\d{9,12})").find(url)
            ?.groupValues
            ?.getOrNull(1)
            ?.toULongOrNull()
        return pathMatch ?: (nowUnix + 18_000u)
    }

    private fun completeCaptureFromUrl(
        rawUrl: String,
        rawMimeHint: String? = null,
        bitrateHint: Int = 136_000,
        isHls: Boolean = false,
    ) {
        val capture = activeCapture ?: return
        if (capture.deferred.isCompleted) return

        val cleanedUrl = if (isHls) rawUrl else stripMseChunkParams(rawUrl)
        val parsedUri = runCatching { Uri.parse(cleanedUrl) }.getOrNull()
        val cleanMime = if (isHls) {
            "application/x-mpegURL"
        } else {
            val queryMime = parsedUri?.getQueryParameter("mime").orEmpty()
            val effectiveMimeRaw = rawMimeHint?.takeIf { it.isNotBlank() } ?: queryMime
            when {
                effectiveMimeRaw.contains("webm", ignoreCase = true) -> "audio/webm"
                effectiveMimeRaw.contains("mp4", ignoreCase = true) -> "audio/mp4"
                else -> "audio/webm"
            }
        }
        val codec = if (cleanMime == "audio/webm") AudioCodec.OPUS else AudioCodec.AAC

        val info = StreamInfo(
            videoId = capture.videoId,
            url = cleanedUrl,
            userAgent = capture.userAgent,
            mimeType = cleanMime,
            codec = codec,
            bitrate = bitrateHint.toUInt(),
            sampleRateHz = if (isHls) 44_100u else 48_000u,
            contentLength = if (isHls) null else parsedUri?.getQueryParameter("clen")?.toULongOrNull(),
            expiresAtUnix = extractExpireUnix(cleanedUrl),
            loudnessDb = null,
            clientUsed = if (isHls) "WEBVIEW_HLS" else "WEBVIEW_SESSION",
            playabilityStatus = "OK",
            isHls = isHls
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

    private fun ensureAttachedToActivityWindow(wv: WebView, activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val rootContent = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (wv.parent === rootContent) return
        (wv.parent as? ViewGroup)?.removeView(wv)

        val oneDpPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            1f,
            activity.resources.displayMetrics
        ).toInt().coerceAtLeast(1)

        val lp = FrameLayout.LayoutParams(oneDpPx, oneDpPx, Gravity.BOTTOM or Gravity.START)
        wv.alpha = 0f
        wv.isFocusable = false
        wv.isFocusableInTouchMode = false
        wv.isClickable = false
        wv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        rootContent.addView(wv, lp)
    }

    private val EXTRACT_AND_TRIGGER_JS = """
        (function() {
            try {
                var pr = window.ytInitialPlayerResponse
                    || (window.ytplayer && window.ytplayer.config && window.ytplayer.config.args && window.ytplayer.config.args.raw_player_response);
                var sd = pr && pr.streamingData;
                if (sd) {
                    var fmts = (sd.adaptiveFormats || []).concat(sd.formats || []);
                    var best = null;
                    for (var i = 0; i < fmts.length; i++) {
                        var f = fmts[i];
                        if (f && f.url && f.mimeType && f.mimeType.indexOf('audio/') === 0) {
                            if (!best || (f.bitrate || 0) > (best.bitrate || 0)) best = f;
                        }
                    }
                    if (best && best.url) {
                        UnheardBridge.onStreamFound(best.url, best.mimeType, best.bitrate || 128000, false);
                        return;
                    }
                    if (sd.hlsManifestUrl && sd.hlsManifestUrl.length > 10) {
                        UnheardBridge.onStreamFound(sd.hlsManifestUrl, 'application/x-mpegURL', 128000, true);
                        return;
                    }
                }
                var kickMutedPlay = function() {
                    var mp = document.getElementById('movie_player');
                    if (mp && mp.mute) { try { mp.mute(); } catch(e){} }
                    if (mp && mp.playVideo) { try { mp.playVideo(); } catch(e){} }
                    var els = document.querySelectorAll('video, audio');
                    for (var j = 0; j < els.length; j++) {
                        els[j].muted = true;
                        els[j].volume = 0;
                        var p = els[j].play();
                        if (p && p.catch) p.catch(function(){});
                    }
                    var btn = document.querySelector('.ytp-large-play-button, button.ytp-play-button, .player-controls-play-pause-icon');
                    if (btn && btn.click) { try { btn.click(); } catch(e){} }
                };
                kickMutedPlay();
                setTimeout(kickMutedPlay, 450);
                setTimeout(kickMutedPlay, 1200);
            } catch (e) {}
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebViewOnMain(appContext: Context, vault: SecureVault): WebView {
        val activity = hostActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }

        sharedWebView?.let { existing ->
            if (activity != null) ensureAttachedToActivityWindow(existing, activity)
            existing.onResume()
            existing.resumeTimers()
            return existing
        }

        val hostCtx = activity ?: appContext
        val wv = WebView(hostCtx).apply {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)

            val savedCookies = YoutubeCookieBridge.getEffectiveCookies(vault)
            if (!savedCookies.isNullOrBlank()) {
                for (pair in savedCookies.split(';')) {
                    val trimmed = pair.trim()
                    if (trimmed.contains('=')) {
                        cm.setCookie("https://m.youtube.com", "$trimmed; Domain=.youtube.com; Path=/; Secure")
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

                    // 1. Capture direct audio playback stream from googlevideo.com immediately
                    if (lower.contains("googlevideo.com/videoplayback") &&
                        (lower.contains("mime=audio") || lower.contains("mime%3daudio"))
                    ) {
                        completeCaptureFromUrl(reqUrl, isHls = false)
                        return emptyResponse()
                    }

                    // 2. Capture HLS master manifest from googlevideo.com if triggered by mobile Safari/Chrome player
                    if (lower.contains("manifest.googlevideo.com/api/manifest/hls") &&
                        lower.contains(".m3u8")
                    ) {
                        completeCaptureFromUrl(reqUrl, rawMimeHint = "application/x-mpegURL", isHls = true)
                        return emptyResponse()
                    }

                    // 3. Block video streams, images, fonts, third-party CSS, ads, and telemetry for 3x faster 4G load
                    if (lower.contains("googlevideo.com/videoplayback") &&
                        (lower.contains("mime=video") || lower.contains("mime%3dvideo"))
                    ) {
                        return emptyResponse()
                    }

                    val acceptHeader = request.requestHeaders?.get("Accept")?.lowercase().orEmpty()
                    val isStylesheet = acceptHeader.contains("text/css") || lower.contains(".css")
                    val isThirdPartyCss = isStylesheet && !lower.contains("youtube.com")
                    if (isThirdPartyCss ||
                        acceptHeader.startsWith("image/") ||
                        lower.contains("i.ytimg.com") ||
                        lower.contains("yt3.ggpht.com") ||
                        lower.contains("googleusercontent.com") ||
                        lower.contains("fonts.gstatic.com") ||
                        lower.contains("fonts.googleapis.com") ||
                        lower.contains("doubleclick.net") ||
                        lower.contains("googlesyndication.com") ||
                        lower.contains("googleadservices.com") ||
                        lower.contains("/api/stats/") ||
                        lower.contains("/youtubei/v1/log_event") ||
                        lower.contains("/ptracking") ||
                        lower.contains("/pagead/") ||
                        lower.endsWith(".woff2") ||
                        lower.endsWith(".woff") ||
                        lower.endsWith(".ttf") ||
                        lower.endsWith(".jpg") ||
                        lower.endsWith(".jpeg") ||
                        lower.endsWith(".webp") ||
                        lower.endsWith(".png") ||
                        lower.endsWith(".gif") ||
                        lower.endsWith(".svg")
                    ) {
                        return emptyResponse(if (isStylesheet) "text/css" else "text/plain")
                    }
                    return null
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    if (url != null && url != "about:blank") {
                        view?.evaluateJavascript(EXTRACT_AND_TRIGGER_JS, null)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url != null && url != "about:blank") {
                        view?.evaluateJavascript(EXTRACT_AND_TRIGGER_JS, null)
                    }
                }
            }
        }

        if (activity != null) {
            ensureAttachedToActivityWindow(wv, activity)
        }
        wv.onResume()
        wv.resumeTimers()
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
            sharedWebView?.let { wv ->
                wv.stopLoading()
                wv.loadUrl("about:blank")
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.removeAllViews()
                wv.destroy()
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
                // Lightweight mobile watch page (~3-5x faster than music.youtube.com Polymer SPA on 4G!)
                wv.loadUrl("https://m.youtube.com/watch?v=$videoId")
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
