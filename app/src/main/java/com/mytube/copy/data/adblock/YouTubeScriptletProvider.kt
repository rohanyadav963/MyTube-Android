package com.mytube.copy.data.adblock

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides lightweight, idempotent YouTube anti-ad JavaScript scriptlets and cosmetic CSS rules.
 *
 * Supports dynamic remote updates by loading from `filesDir/adblock/active_scriptlet.js` when
 * available, falling back seamlessly to the bundled baseline scriptlet.
 */
@Singleton
class YouTubeScriptletProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val adBlockDir: File by lazy {
        File(context.filesDir, "adblock").apply { mkdirs() }
    }

    private val dynamicScriptletFile: File
        get() = File(adBlockDir, SCRIPTLET_FILE_NAME)

    @Volatile
    private var cachedScriptlet: String? = null

    fun getScriptletJs(): String {
        cachedScriptlet?.let { return it }
        val loaded = runCatching {
            if (dynamicScriptletFile.exists() && dynamicScriptletFile.length() > 50L) {
                dynamicScriptletFile.readText(Charsets.UTF_8)
            } else {
                DEFAULT_YOUTUBE_ANTI_AD_JS
            }
        }.getOrDefault(DEFAULT_YOUTUBE_ANTI_AD_JS)
        cachedScriptlet = loaded
        return loaded
    }

    /**
     * Atomically persists a remotely updated scriptlet file and refreshes the in-memory cache.
     */
    fun saveDynamicScriptlet(js: String): Boolean {
        if (js.isBlank() || js.length < 50) return false
        return runCatching {
            val tmp = File(adBlockDir, "$SCRIPTLET_FILE_NAME.tmp")
            tmp.writeText(js, Charsets.UTF_8)
            if (tmp.renameTo(dynamicScriptletFile)) {
                cachedScriptlet = js
                true
            } else {
                dynamicScriptletFile.writeText(js, Charsets.UTF_8)
                tmp.delete()
                cachedScriptlet = js
                true
            }
        }.getOrDefault(false)
    }

    companion object {
        const val SCRIPTLET_FILE_NAME = "active_scriptlet.js"

        val DEFAULT_YOUTUBE_ANTI_AD_JS: String = """
            (function() {
                if (window.__mytubeShieldsInstalled) return;
                window.__mytubeShieldsInstalled = true;

                const AD_KEYS = ['adPlacements', 'playerAds', 'adSlots', 'instreamVideoAdRenderer'];
                const PLAYER_ENDPOINT = '/youtubei/v1/player';

                function pruneAdKeys(obj) {
                    if (!obj || typeof obj !== 'object') return obj;
                    if (Array.isArray(obj)) {
                        for (let i = obj.length - 1; i >= 0; i--) {
                            const item = obj[i];
                            if (item && typeof item === 'object' && ('instreamVideoAdRenderer' in item)) {
                                obj.splice(i, 1);
                            } else {
                                pruneAdKeys(item);
                            }
                        }
                        return obj;
                    }
                    for (const key of AD_KEYS) {
                        if (key in obj) {
                            if (Array.isArray(obj[key])) obj[key] = [];
                            else delete obj[key];
                        }
                    }
                    for (const k of Object.keys(obj)) {
                        if (obj[k] && typeof obj[k] === 'object') {
                            pruneAdKeys(obj[k]);
                        }
                    }
                    return obj;
                }

                // 1. Neutralize ytInitialPlayerResponse ad keys immediately.
                try {
                    let _initial = window.ytInitialPlayerResponse;
                    if (_initial) pruneAdKeys(_initial);
                    Object.defineProperty(window, 'ytInitialPlayerResponse', {
                        configurable: true,
                        get: function() { return _initial; },
                        set: function(val) { _initial = pruneAdKeys(val); }
                    });
                } catch (_) {}

                // 2. Intercept window.fetch for /youtubei/v1/player responses.
                if (typeof window.fetch === 'function') {
                    const origFetch = window.fetch;
                    window.fetch = async function(...args) {
                        const res = await origFetch.apply(this, args);
                        try {
                            const url = typeof args[0] === 'string' ? args[0] : (args[0] && args[0].url) || '';
                            if (url.includes(PLAYER_ENDPOINT)) {
                                const text = await res.clone().text();
                                const json = JSON.parse(text);
                                const pruned = JSON.stringify(pruneAdKeys(json));
                                return new Response(pruned, {
                                    status: res.status,
                                    statusText: res.statusText,
                                    headers: res.headers
                                });
                            }
                        } catch (_) {}
                        return res;
                    };
                }

                // 3. Intercept XMLHttpRequest for /youtubei/v1/player responses.
                try {
                    const origOpen = XMLHttpRequest.prototype.open;
                    const origSend = XMLHttpRequest.prototype.send;
                    XMLHttpRequest.prototype.open = function(method, url) {
                        this.__mytubeUrl = typeof url === 'string' ? url : '';
                        return origOpen.apply(this, arguments);
                    };
                    XMLHttpRequest.prototype.send = function() {
                        if (this.__mytubeUrl && this.__mytubeUrl.includes(PLAYER_ENDPOINT)) {
                            this.addEventListener('readystatechange', function() {
                                if (this.readyState === 4 && this.responseText) {
                                    try {
                                        const pruned = JSON.stringify(pruneAdKeys(JSON.parse(this.responseText)));
                                        Object.defineProperty(this, 'responseText', { value: pruned, configurable: true });
                                        Object.defineProperty(this, 'response', { value: pruned, configurable: true });
                                    } catch (_) {}
                                }
                            });
                        }
                        return origSend.apply(this, arguments);
                    };
                } catch (_) {}

                // 4. Cosmetic CSS hiding & residual ad auto-skip / fast-forward observer.
                function injectCosmeticStyles() {
                    if (document.getElementById('mytube-shields-css')) return;
                    const root = document.head || document.documentElement;
                    if (!root) return;
                    const style = document.createElement('style');
                    style.id = 'mytube-shields-css';
                    style.textContent = [
                        '.ytp-ad-module,',
                        '.ytp-ad-overlay-container,',
                        '.ytp-ad-text-overlay,',
                        'ytd-ad-slot-renderer,',
                        'ytd-promoted-sparkles-web-renderer,',
                        'ytm-promoted-sparkles-web-renderer,',
                        'ytm-promoted-video-renderer { display: none !important; }'
                    ].join('\n');
                    root.appendChild(style);
                }

                function skipResidualAds() {
                    const skipBtn = document.querySelector(
                        '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button'
                    );
                    if (skipBtn) skipBtn.click();

                    const player = document.querySelector('.html5-video-player');
                    if (player && player.classList.contains('ad-showing')) {
                        const video = player.querySelector('video');
                        if (video && isFinite(video.duration) && video.duration > 0) {
                            video.muted = true;
                            video.currentTime = video.duration;
                        }
                    }
                }

                function installObserver() {
                    injectCosmeticStyles();
                    skipResidualAds();
                    if (!document.documentElement) return false;
                    try {
                        const observer = new MutationObserver(function() {
                            injectCosmeticStyles();
                            skipResidualAds();
                        });
                        observer.observe(document.documentElement, { childList: true, subtree: true });
                        return true;
                    } catch (_) {
                        return false;
                    }
                }

                if (!installObserver()) {
                    document.addEventListener('DOMContentLoaded', installObserver, { once: true });
                }
            })();
        """.trimIndent()
    }
}
