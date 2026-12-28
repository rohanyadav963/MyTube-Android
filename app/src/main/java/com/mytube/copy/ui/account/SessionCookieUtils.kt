package com.mytube.copy.ui.account

import java.net.URI

object SessionCookieUtils {
    const val GOOGLE_LOGIN_URL =
        "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fm.youtube.com%2F"

    const val MOBILE_CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36"

    val YOUTUBE_COOKIE_ORIGINS = listOf(
        "https://youtube.com",
        "https://m.youtube.com",
        "https://www.youtube.com"
    )

    private val REQUIRED_SESSION_COOKIE_NAMES = setOf("SID", "HSID", "SSID", "SAPISID")

    /**
     * Returns true if the HTTP Cookie header contains at least one non-empty
     * Google/YouTube authenticated session cookie (SID, HSID, SSID, or SAPISID).
     */
    fun hasYouTubeSessionCookies(cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrBlank()) return false
        return cookieHeader.split(";").any { part ->
            val eqIndex = part.indexOf('=')
            if (eqIndex <= 0) return@any false
            val name = part.substring(0, eqIndex).trim()
            val value = part.substring(eqIndex + 1).trim()
            name in REQUIRED_SESSION_COOKIE_NAMES && value.isNotEmpty()
        }
    }

    /**
     * Returns true when [url] belongs to youtube.com or any of its subdomains.
     */
    fun isYouTubeHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return false
        return host == "youtube.com" || host.endsWith(".youtube.com")
    }
}
