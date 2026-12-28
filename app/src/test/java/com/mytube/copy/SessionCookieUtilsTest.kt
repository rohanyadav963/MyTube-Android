package com.mytube.copy

import com.mytube.copy.ui.account.SessionCookieUtils
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCookieUtilsTest {

    @Test
    fun `detects valid YouTube session cookies`() {
        assertTrue(SessionCookieUtils.hasYouTubeSessionCookies("PREF=tz=Asia.Kolkata; SID=abc123; VISITOR_INFO1_LIVE=xyz"))
        assertTrue(SessionCookieUtils.hasYouTubeSessionCookies("HSID=token_value"))
        assertTrue(SessionCookieUtils.hasYouTubeSessionCookies("SSID=secure_session_id"))
        assertTrue(SessionCookieUtils.hasYouTubeSessionCookies("foo=bar; SAPISID=hash/value"))
    }

    @Test
    fun `rejects missing empty or unrelated cookies`() {
        assertFalse(SessionCookieUtils.hasYouTubeSessionCookies(null))
        assertFalse(SessionCookieUtils.hasYouTubeSessionCookies(""))
        assertFalse(SessionCookieUtils.hasYouTubeSessionCookies("SID=; HSID=   "))
        assertFalse(SessionCookieUtils.hasYouTubeSessionCookies("PREF=f1=50000000; YSC=abc"))
    }

    @Test
    fun `matches youtube hosts and rejects lookalike domains`() {
        assertTrue(SessionCookieUtils.isYouTubeHost("https://youtube.com/"))
        assertTrue(SessionCookieUtils.isYouTubeHost("https://m.youtube.com/feed/subscriptions"))
        assertTrue(SessionCookieUtils.isYouTubeHost("https://www.youtube.com/watch?v=123"))

        assertFalse(SessionCookieUtils.isYouTubeHost("https://accounts.google.com/signin"))
        assertFalse(SessionCookieUtils.isYouTubeHost("https://notyoutube.com/"))
        assertFalse(SessionCookieUtils.isYouTubeHost("https://google.com"))
        assertFalse(SessionCookieUtils.isYouTubeHost(null))
    }

    @Test
    fun `user agent omits wv token and login redirects to youtube`() {
        assertFalse(
            "User-Agent must not contain WebView token '; wv'",
            SessionCookieUtils.MOBILE_CHROME_USER_AGENT.contains("; wv")
        )
        assertTrue(SessionCookieUtils.MOBILE_CHROME_USER_AGENT.contains("Chrome/"))
        assertTrue(SessionCookieUtils.GOOGLE_LOGIN_URL.contains("accounts.google.com"))
        assertTrue(SessionCookieUtils.GOOGLE_LOGIN_URL.contains("m.youtube.com"))
    }
}
