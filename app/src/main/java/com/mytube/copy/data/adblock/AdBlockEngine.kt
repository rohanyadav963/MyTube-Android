package com.mytube.copy.data.adblock

/**
 * Result returned by [AdBlockEngine.shouldBlockRequest].
 */
data class BlockDecision(
    val shouldBlock: Boolean,
    val matchedRule: String? = null,
    val reason: String? = null
) {
    companion object {
        val ALLOW = BlockDecision(shouldBlock = false)
    }
}

/**
 * Modular ad-blocking interface allowing seamless swapping or upgrades
 * of the underlying network filter matcher (e.g., Rust adblock-rust via JNI later).
 */
interface AdBlockEngine {
    val activeRuleCount: Int
    val totalBlockedInSession: Long
    var isEnabled: Boolean

    /**
     * Evaluates whether a network request should be blocked.
     *
     * @param url Full target request URL.
     * @param pageUrl URL of the top-level document making the request.
     * @param resourceType Request category (e.g., "script", "xmlhttprequest", "image", "media", "other").
     */
    fun shouldBlockRequest(
        url: String,
        pageUrl: String = "",
        resourceType: String = "other"
    ): BlockDecision

    /**
     * Atomically replaces the active compiled ruleset from Adblock Plus / EasyList / uBlock syntax lines.
     * Returns the number of compiled active rules.
     */
    fun loadRules(lines: Sequence<String>): Int

    /**
     * Convenience overload for loading raw filter text.
     */
    fun loadRulesFromText(rawText: String): Int = loadRules(rawText.lineSequence())
}
