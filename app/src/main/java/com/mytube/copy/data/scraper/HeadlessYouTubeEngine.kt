package com.mytube.copy.data.scraper

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.FrameLayout
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.mytube.copy.data.adblock.AdBlockEngine
import com.mytube.copy.data.adblock.ShieldedWebViewClient
import com.mytube.copy.data.adblock.YouTubeScriptletProvider
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.ui.account.SessionCookieUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

data class ExtractedPageData(
    val initialDataJson: String? = null,
    val domFallbackJson: String? = null
)

/**
 * Thread-safe, coroutine-driven headless shielded WebView engine for live YouTube extraction.
 *
 * Key v2.0.2 reliability fixes:
 * - Never calls global `WebView.pauseTimers()` (which froze timers in GoogleLoginScreen).
 * - Executes 100% of WebView API calls strictly on [Dispatchers.Main].
 * - Decodes hex-escaped single-quoted `var ytInitialData = '\x7b...'` served by `m.youtube.com`.
 * - Polls for SPA hydration (up to timeout) before falling back to live DOM selectors.
 * - Uses `activeSniffDone` fast wake-up + `ytInitialPlayerResponse.streamingData` fallback.
 */
@Singleton
class HeadlessYouTubeEngine @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val adBlockEngine: AdBlockEngine,
    private val scriptletProvider: YouTubeScriptletProvider,
    private val preferencesManager: UserPreferencesManager
) {
    private val mutex = Mutex()
    private val gson = Gson()
    private var activityRef: WeakReference<Activity>? = null
    private var webView: WebView? = null

    @Volatile
    private var activeSniffer: SniffedStreamAccumulator? = null

    @Volatile
    private var activeSniffDone: CompletableDeferred<StreamData?>? = null

    @Volatile
    private var activePageLoaded: CompletableDeferred<Unit>? = null

    fun attachHost(activity: Activity) {
        activityRef = WeakReference(activity)
        val existing = webView ?: return
        activity.runOnUiThread {
            if (existing.parent == null) {
                attachToActivityRoot(activity, existing)
            }
        }
    }

    fun detachHost(activity: Activity) {
        if (activityRef?.get() === activity) {
            activityRef = null
            val existing = webView ?: return
            activity.runOnUiThread {
                (existing.parent as? ViewGroup)?.removeView(existing)
            }
        }
    }

    suspend fun extractPageData(
        targetUrl: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ): ExtractedPageData = mutex.withLock {
        val loaded = CompletableDeferred<Unit>()
        activePageLoaded = loaded

        try {
            wakeAndLoad(targetUrl)
            withTimeoutOrNull(timeoutMs) {
                loaded.await()
            }

            // Poll briefly until either ytInitialData contains video renderers or DOM cards hydrate.
            var bestInitialData: String? = null
            var bestDomJson: String? = null
            val pollDeadline = System.currentTimeMillis() + 4_200L

            while (System.currentTimeMillis() < pollDeadline) {
                val initialDataJson = evaluateJsString(EXTRACT_INITIAL_DATA_JS)
                    ?.takeUnless { it == "null" || it.isBlank() }
                if (initialDataJson != null) {
                    bestInitialData = initialDataJson
                    if (containsVideoMarkers(initialDataJson)) {
                        break
                    }
                }

                val domJson = evaluateJsString(EXTRACT_DOM_VIDEOS_JS)
                    ?.takeUnless { it == "null" || it.isBlank() || it == "[]" }
                if (domJson != null) {
                    bestDomJson = domJson
                    break
                }
                delay(350)
            }

            ExtractedPageData(
                initialDataJson = bestInitialData,
                domFallbackJson = bestDomJson
            )
        } finally {
            activePageLoaded = null
            sleepWebView()
        }
    }

    suspend fun sniffVideoStream(
        videoId: String,
        timeoutMs: Long = STREAM_TIMEOUT_MS
    ): StreamData? = mutex.withLock {
        val accumulator = SniffedStreamAccumulator(videoId)
        val completed = CompletableDeferred<StreamData?>()
        activeSniffer = accumulator
        activeSniffDone = completed

        val watchUrl = "https://m.youtube.com/watch?v=$videoId"
        try {
            wakeAndLoad(watchUrl)

            val stream = withTimeoutOrNull(timeoutMs) {
                var elapsed = 0L
                val step = 150L
                while (elapsed < timeoutMs) {
                    if (accumulator.hasMp4HdPair()) {
                        return@withTimeoutOrNull accumulator.buildStreamData()
                    }
                    if (completed.isCompleted) {
                        return@withTimeoutOrNull completed.await()
                    }
                    // After 3.5s, inspect ytInitialPlayerResponse.streamingData as fast fallback.
                    if (elapsed == 1_200L || elapsed == 2_800L) {
                        withContext(Dispatchers.Main) {
                            webView?.evaluateJavascript(AUTO_TRIGGER_PLAY_JS, null)
                        }
                    }
                    if (elapsed == 2_400L || elapsed == 4_200L) {
                        tryExtractFromPlayerResponse(accumulator)
                    }
                    if (elapsed >= 4_500L && accumulator.hasPlayableFallback()) {
                        return@withTimeoutOrNull accumulator.buildStreamData()
                    }
                    delay(step)
                    elapsed += step
                }
                tryExtractFromPlayerResponse(accumulator)
                accumulator.buildStreamData()
            } ?: run {
                tryExtractFromPlayerResponse(accumulator)
                accumulator.buildStreamData()
            }

            stream
        } finally {
            activeSniffer = null
            activeSniffDone = null
            sleepWebView()
        }
    }

    private suspend fun tryExtractFromPlayerResponse(accumulator: SniffedStreamAccumulator) {
        val rawJson = evaluateJsString(EXTRACT_PLAYER_STREAMING_DATA_JS) ?: return
        val root = runCatching { JsonParser.parseString(rawJson).asJsonObject }.getOrNull() ?: return
        val cookie = withContext(Dispatchers.Main) {
            runCatching {
                CookieManager.getInstance().getCookie("https://m.youtube.com")
                    ?: CookieManager.getInstance().getCookie("https://youtube.com")
            }.getOrNull()
        }
        val headers = buildMap<String, String> {
            put("User-Agent", SessionCookieUtils.MOBILE_CHROME_USER_AGENT)
            put("Referer", "https://m.youtube.com/")
            if (!cookie.isNullOrBlank()) put("Cookie", cookie)
        }
        val urls = root.getAsJsonArray("urls") ?: return
        for (el in urls) {
            if (el.isJsonPrimitive) {
                accumulator.onCandidateUrl(el.asString, headers)
            }
        }
    }

    private fun containsVideoMarkers(json: String): Boolean {
        return json.contains("videoWithContextRenderer") ||
            json.contains("videoRenderer") ||
            json.contains("compactVideoRenderer")
    }

    private suspend fun wakeAndLoad(url: String) = withContext(Dispatchers.Main) {
        val wv = ensureWebView()
        wv.onResume()
        wv.loadUrl(url)
    }

    private suspend fun sleepWebView() = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext
        runCatching {
            wv.stopLoading()
            wv.loadUrl("about:blank")
            // Do NOT call global wv.pauseTimers() — it freezes GoogleLoginScreen WebView timers too!
            wv.onPause()
        }
    }

    private suspend fun evaluateJsString(script: String): String? = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext null
        val result = CompletableDeferred<String?>()
        wv.evaluateJavascript(script) { raw ->
            if (raw.isNullOrBlank() || raw == "null") {
                result.complete(null)
            } else {
                val decoded = runCatching { gson.fromJson(raw, String::class.java) }
                    .getOrDefault(raw)
                result.complete(decoded)
            }
        }
        withTimeoutOrNull(3_000L) { result.await() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(): WebView {
        webView?.let { return it }

        val hostActivity = activityRef?.get()
        val creationContext = hostActivity ?: appContext
        val created = WebView(creationContext).apply {
            visibility = View.INVISIBLE
            layoutParams = FrameLayout.LayoutParams(1, 1)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                blockNetworkImage = true
                mediaPlaybackRequiresUserGesture = false
                userAgentString = SessionCookieUtils.MOBILE_CHROME_USER_AGENT
            }

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            webViewClient = object : ShieldedWebViewClient(
                adBlockEngine = adBlockEngine,
                scriptletProvider = scriptletProvider,
                preferencesManager = preferencesManager
            ) {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url != null && url != "about:blank") {
                        activePageLoaded?.complete(Unit)
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val targetUrl = request?.url?.toString()
                    if (targetUrl != null && StreamSniffer.isGooglevideoPlaybackUrl(targetUrl)) {
                        // First let ShieldedWebViewClient block ad-tagged googlevideo requests (ctier=/oad=).
                        val blocked = super.shouldInterceptRequest(view, request)
                        if (blocked != null) return blocked

                        val sniffer = activeSniffer
                        if (sniffer != null) {
                            val headers = buildMap<String, String> {
                                request.requestHeaders["User-Agent"]?.let { put("User-Agent", it) }
                                    ?: put("User-Agent", SessionCookieUtils.MOBILE_CHROME_USER_AGENT)
                                put("Referer", request.requestHeaders["Referer"] ?: "https://m.youtube.com/")
                                val cookie = runCatching {
                                    CookieManager.getInstance().getCookie("https://m.youtube.com")
                                        ?: CookieManager.getInstance().getCookie("https://youtube.com")
                                }.getOrNull()
                                if (!cookie.isNullOrBlank()) {
                                    put("Cookie", cookie)
                                }
                            }
                            sniffer.onCandidateUrl(targetUrl, headers)
                            if (sniffer.hasMp4HdPair()) {
                                activeSniffDone?.complete(sniffer.buildStreamData())
                            }
                        }
                        return null
                    }
                    return super.shouldInterceptRequest(view, request)
                }
            }
        }

        if (hostActivity != null) {
            attachToActivityRoot(hostActivity, created)
        }
        webView = created
        return created
    }

    private fun attachToActivityRoot(activity: Activity, view: WebView) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (view.parent == null) {
            root.addView(view, FrameLayout.LayoutParams(1, 1))
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 10_000L
        const val STREAM_TIMEOUT_MS = 10_000L

        /**
         * Safely extracts `window.ytInitialData` OR decodes hex-escaped single-quoted
         * `var ytInitialData = '\x7b\x22...';` served by `m.youtube.com`.
         */
        private const val EXTRACT_INITIAL_DATA_JS = """
            (function() {
                try {
                    if (window.ytInitialData && typeof window.ytInitialData === 'object') {
                        return JSON.stringify(window.ytInitialData);
                    }
                    const scripts = document.querySelectorAll('script');
                    for (const s of scripts) {
                        const text = s.textContent || '';
                        const marker = 'var ytInitialData = ';
                        const idx = text.indexOf(marker);
                        if (idx < 0) continue;
                        const start = idx + marker.length;
                        const firstChar = text.charAt(start);
                        if (firstChar === "'" || firstChar === '"') {
                            const endQuote = text.indexOf(firstChar + ';', start + 1);
                            if (endQuote > start) {
                                const escaped = text.substring(start + 1, endQuote);
                                const decoded = escaped
                                    .replace(/\\x([0-9A-Fa-f]{2})/g, function(_, hex) {
                                        return String.fromCharCode(parseInt(hex, 16));
                                    })
                                    .replace(/\\u([0-9A-Fa-f]{4})/g, function(_, hex) {
                                        return String.fromCharCode(parseInt(hex, 16));
                                    })
                                    .replace(/\\\//g, '/')
                                    .replace(/\\'/g, "'")
                                    .replace(/\\\\/g, '\\');
                                return decoded;
                            }
                        } else if (firstChar === '{') {
                            const endObj = text.indexOf('};', start);
                            if (endObj > start) {
                                return text.substring(start, endObj + 1);
                            }
                        }
                    }
                } catch (_) {}
                return null;
            })();
        """

        /**
         * Verified live 2026 `m.youtube.com` DOM card fallback extractor.
         */
        private const val EXTRACT_DOM_VIDEOS_JS = """
            (function() {
                try {
                    const cards = document.querySelectorAll(
                        'ytm-video-with-context-renderer, ytm-compact-video-renderer, ytd-video-renderer'
                    );
                    const out = [];
                    for (const card of cards) {
                        const link = card.querySelector('a[href*="/watch?v="]');
                        if (!link) continue;
                        const href = link.getAttribute('href') || '';
                        const match = href.match(/[?&]v=([a-zA-Z0-9_-]{8,16})/);
                        if (!match) continue;
                        const id = match[1];
                        const titleEl = card.querySelector('h3, h4, #video-title, .media-item-headline');
                        const timeEl = card.querySelector(
                            'ytm-thumbnail-overlay-time-status-renderer, ytm-time-status-renderer, .badge-shape-wiz__text, .ytm-badge-shape-wiz__text'
                        );
                        const bylineEl = card.querySelector('ytm-badge-and-byline-renderer, .subhead, .YtmBadgeAndBylineRendererItemByline');
                        const title = titleEl ? (titleEl.textContent || '').trim() : '';
                        if (!title) continue;
                        const rawByline = bylineEl ? (bylineEl.textContent || '').trim() : '';
                        const bylineParts = rawByline.split('\u2022').map(function(p) { return p.trim(); }).filter(Boolean);
                        const durationRaw = timeEl ? (timeEl.textContent || '').trim() : '';
                        out.push({
                            id: id,
                            title: title,
                            thumbnailUrl: 'https://i.ytimg.com/vi/' + id + '/hq720.jpg',
                            duration: durationRaw,
                            channelName: bylineParts[0] || 'YouTube Creator',
                            viewsText: bylineParts[1] || '',
                            uploadedAt: bylineParts[2] || ''
                        });
                        if (out.length >= 25) break;
                    }
                    return JSON.stringify(out);
                } catch (_) {
                    return null;
                }
            })();
        """

        private const val EXTRACT_PLAYER_STREAMING_DATA_JS = """
            (function() {
                try {
                    const pr = window.ytInitialPlayerResponse;
                    if (!pr || !pr.streamingData) return null;
                    const urls = [];
                    const list = [].concat(pr.streamingData.formats || [], pr.streamingData.adaptiveFormats || []);
                    for (const f of list) {
                        if (f && typeof f.url === 'string' && f.url.indexOf('googlevideo.com/videoplayback') >= 0) {
                            urls.push(f.url);
                        }
                    }
                    return urls.length > 0 ? JSON.stringify({ urls: urls }) : null;
                } catch (_) {
                    return null;
                }
            })();
        """

        private const val AUTO_TRIGGER_PLAY_JS = """
            (function() {
                try {
                    const video = document.querySelector('video');
                    if (video) {
                        video.muted = true;
                        video.play().catch(function(){});
                    }
                    const playBtn = document.querySelector('.ytp-large-play-button, button[aria-label*="Play"]');
                    if (playBtn) playBtn.click();
                } catch (_) {}
            })();
        """
    }
}
