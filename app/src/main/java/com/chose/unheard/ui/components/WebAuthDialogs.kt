package com.chose.unheard.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.PkceHelper
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.theme.LocalUnheardTokens

private fun hasAuthenticatedYoutubeCookie(cookies: String?): Boolean {
    if (cookies.isNullOrBlank()) return false
    return cookies.contains("SAPISID=") ||
        cookies.contains("__Secure-3PAPISID=") ||
        cookies.contains("__Secure-1PAPISID=")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YtmLoginWebViewDialog(
    onDismiss: () -> Unit,
    onCookiesCaptured: (String) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    var isLoading by remember { mutableStateOf(true) }
    var latestCookies by remember { mutableStateOf("") }
    val hasAuthSession = hasAuthenticatedYoutubeCookie(latestCookies)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.background)
                .statusBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                ThemedBackButton(onClick = onDismiss)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tokens.formatHeading(strings.loginWebViewTitle),
                        color = tokens.textPrimary,
                        fontFamily = tokens.headingFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                    )
                    Text(
                        text = strings.loginGooglePrivacyNote,
                        color = tokens.textMuted,
                        fontFamily = tokens.bodyFont,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(8.dp))
                val btnShape = RoundedCornerShape(tokens.buttonRadius)
                Box(
                    modifier = Modifier
                        .clip(btnShape)
                        .background(if (hasAuthSession) Color.White else tokens.disabledFill, btnShape)
                        .border(
                            BorderStroke(
                                1.dp,
                                if (tokens.style == AppThemeStyle.BRUTALISTA) Color.White else Color.Transparent
                            ),
                            btnShape
                        )
                        .clickable(enabled = latestCookies.isNotBlank()) {
                            CookieManager.getInstance().flush()
                            val captured = CookieManager.getInstance()
                                .getCookie("https://music.youtube.com")
                                .orEmpty()
                                .ifBlank { latestCookies }
                            if (captured.isNotBlank()) {
                                onCookiesCaptured(captured)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = tokens.formatHeading(strings.loginWebViewSaveBtn),
                        color = if (hasAuthSession) Color.Black else tokens.textSecondary,
                        fontFamily = tokens.headingFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }
            }

            if (isLoading) {
                LinearProgressIndicator(
                    color = Color.White,
                    trackColor = tokens.borderSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        val cookieMgr = CookieManager.getInstance()
                        cookieMgr.setAcceptCookie(true)
                        cookieMgr.setAcceptThirdPartyCookies(this, true)

                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = settings.userAgentString
                            .replace("; wv", "")

                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isLoading = false
                                val cookies = cookieMgr
                                    .getCookie("https://music.youtube.com")
                                    .orEmpty()
                                latestCookies = cookies
                                if (url?.startsWith("https://music.youtube.com") == true &&
                                    hasAuthenticatedYoutubeCookie(cookies)
                                ) {
                                    cookieMgr.flush()
                                    onCookiesCaptured(cookies)
                                }
                            }
                        }
                        loadUrl("https://music.youtube.com")
                    }
                }
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OpenRouterPkceWebViewDialog(
    authUrl: String,
    onDismiss: () -> Unit,
    onCodeIntercepted: (String) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    var isLoading by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.background)
                .statusBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                ThemedBackButton(onClick = onDismiss)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = tokens.formatHeading("OpenRouter OAuth PKCE"),
                    color = tokens.textPrimary,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
            }

            if (isLoading) {
                LinearProgressIndicator(
                    color = Color.White,
                    trackColor = tokens.borderSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val target = request?.url ?: return false
                                if (target.toString().startsWith(PkceHelper.CALLBACK_URI)) {
                                    val code = target.getQueryParameter("code").orEmpty()
                                    if (code.isNotBlank()) {
                                        onCodeIntercepted(code)
                                    } else {
                                        onDismiss()
                                    }
                                    return true
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isLoading = false
                                if (url != null && url.startsWith(PkceHelper.CALLBACK_URI)) {
                                    val code = Uri.parse(url).getQueryParameter("code").orEmpty()
                                    if (code.isNotBlank()) {
                                        onCodeIntercepted(code)
                                    }
                                }
                            }
                        }
                        loadUrl(authUrl)
                    }
                }
            )
        }
    }
}
