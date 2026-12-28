package com.mytube.copy.ui.account

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mytube.copy.ui.theme.YtAccentRed
import com.mytube.copy.ui.theme.YtBackground
import com.mytube.copy.ui.theme.YtDivider
import com.mytube.copy.ui.theme.YtSurfaceElevated
import com.mytube.copy.ui.theme.YtTextPrimary
import com.mytube.copy.ui.theme.YtTextSecondary

/**
 * Interactive full-screen Google/YouTube login WebView.
 * Detects valid YouTube session cookies (SID, HSID, SSID, SAPISID) upon redirect
 * to youtube.com, flushes CookieManager storage, and notifies the caller to close.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleLoginScreen(
    onLoginSuccess: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var pageTitle by remember { mutableStateOf("Sign in with Google") }
    var currentUrl by remember { mutableStateOf(SessionCookieUtils.GOOGLE_LOGIN_URL) }
    var progress by remember { mutableIntStateOf(0) }
    var didCompleteLogin by remember { mutableStateOf(false) }

    fun checkAndFinalizeLogin(visitedUrl: String?) {
        if (didCompleteLogin) return
        if (!SessionCookieUtils.isYouTubeHost(visitedUrl)) return
        val cookieManager = CookieManager.getInstance()
        val hasValidCookies = SessionCookieUtils.YOUTUBE_COOKIE_ORIGINS.any { origin ->
            SessionCookieUtils.hasYouTubeSessionCookies(cookieManager.getCookie(origin))
        }
        if (hasValidCookies) {
            didCompleteLogin = true
            cookieManager.flush()
            onLoginSuccess()
        }
    }

    val webView = remember(context) {
        WebView(context).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                userAgentString = SessionCookieUtils.MOBILE_CHROME_USER_AGENT
            }

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progress = newProgress
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        pageTitle = title
                    }
                }
            }

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    if (!url.isNullOrBlank()) {
                        currentUrl = url
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val target = request?.url?.toString()
                    if (!target.isNullOrBlank()) {
                        currentUrl = target
                        checkAndFinalizeLogin(target)
                    }
                    return false
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!url.isNullOrBlank()) {
                        currentUrl = url
                        checkAndFinalizeLogin(url)
                    }
                }
            }

            loadUrl(SessionCookieUtils.GOOGLE_LOGIN_URL)
        }
    }

    BackHandler {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            onClose()
        }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                CookieManager.getInstance().flush()
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(YtBackground)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Close login",
                    tint = YtTextPrimary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pageTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = YtTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = currentUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = YtTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = {
                checkAndFinalizeLogin(currentUrl)
                if (!didCompleteLogin) {
                    webView.reload()
                }
            }) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Reload page",
                    tint = YtTextPrimary
                )
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = YtAccentRed,
                trackColor = YtSurfaceElevated
            )
        } else {
            HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
        }

        AndroidView(
            factory = { webView },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}
