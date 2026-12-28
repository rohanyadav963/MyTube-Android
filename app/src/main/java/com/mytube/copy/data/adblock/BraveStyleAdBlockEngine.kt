package com.mytube.copy.data.adblock

import java.net.URI
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * High-speed, lock-free two-layer network filter matcher supporting core
 * Adblock Plus / EasyList / uBlock Origin syntax:
 *
 * - Domain anchors: `||doubleclick.net^`, `||googlesyndication.com^` (O(labels) HashSet suffix lookup)
 * - Domain + path anchors: `||youtube.com/pagead/`
 * - URL path / query patterns: `/pagead/`, `/api/stats/ads`, `ad_type=`, `oad=`, `ctier=`, `&adformat=`, `ptracking`
 * - Exception / whitelist rules: `@@||...` and `@@pattern` (always evaluated first)
 *
 * Safe against comments (`!`), Adblock Plus header lines, cosmetic/scriptlet lines (`##`, `#@#`, `#?#`),
 * empty lines, and malformed entries without crashing or using backtracking regexes.
 */
@Singleton
class BraveStyleAdBlockEngine @Inject constructor() : AdBlockEngine {

    private val enabledFlag = AtomicBoolean(true)
    private val blockedCounter = AtomicLong(0L)
    private val activeSet = AtomicReference(CompiledFilterSet.EMPTY)

    override var isEnabled: Boolean
        get() = enabledFlag.get()
        set(value) = enabledFlag.set(value)

    override val activeRuleCount: Int
        get() = activeSet.get().totalRules

    override val totalBlockedInSession: Long
        get() = blockedCounter.get()

    override fun shouldBlockRequest(
        url: String,
        pageUrl: String,
        resourceType: String
    ): BlockDecision {
        if (!enabledFlag.get() || url.isBlank()) return BlockDecision.ALLOW
        val compiled = activeSet.get()
        if (compiled.totalRules == 0) return BlockDecision.ALLOW

        val normalizedUrl = url.trim().lowercase(Locale.US)
        val requestHost = extractHost(normalizedUrl)
        val pageHost = extractHost(pageUrl.trim().lowercase(Locale.US))
        val isThirdParty = requestHost != null && pageHost != null &&
            !isSameSite(requestHost, pageHost)

        // 1. Always evaluate whitelist / exception rules (@@) first so legitimate streams are never falsely blocked.
        val allowMatch = matchRuleset(
            rules = compiled.allowRules,
            url = normalizedUrl,
            host = requestHost,
            pageHost = pageHost,
            isThirdParty = isThirdParty,
            resourceType = resourceType.lowercase(Locale.US)
        )
        if (allowMatch != null) {
            return BlockDecision(
                shouldBlock = false,
                matchedRule = allowMatch.rule,
                reason = "whitelist"
            )
        }

        // 2. Evaluate block rules.
        val blockMatch = matchRuleset(
            rules = compiled.blockRules,
            url = normalizedUrl,
            host = requestHost,
            pageHost = pageHost,
            isThirdParty = isThirdParty,
            resourceType = resourceType.lowercase(Locale.US)
        )
        return if (blockMatch != null) {
            blockedCounter.incrementAndGet()
            BlockDecision(
                shouldBlock = true,
                matchedRule = blockMatch.rule,
                reason = blockMatch.reason
            )
        } else {
            BlockDecision.ALLOW
        }
    }

    override fun loadRules(lines: Sequence<String>): Int {
        val allowBuilder = RuleBucketBuilder()
        val blockBuilder = RuleBucketBuilder()
        var count = 0

        lines.forEach { rawLine ->
            val parsed = parseRuleLine(rawLine) ?: return@forEach
            count++
            val target = if (parsed.isException) allowBuilder else blockBuilder
            when (parsed.kind) {
                RuleKind.DOMAIN_ONLY -> target.domains[parsed.pattern] = parsed.rule
                RuleKind.DOMAIN_WITH_PATH -> {
                    val existing = target.domainPathRules.getOrPut(parsed.domain!!) { mutableListOf() }
                    existing.add(parsed)
                }
                RuleKind.URL_SUBSTRING -> target.substringRules.add(parsed)
            }
        }

        val compiled = CompiledFilterSet(
            allowRules = allowBuilder.build(),
            blockRules = blockBuilder.build(),
            totalRules = count
        )
        activeSet.set(compiled)
        return count
    }

    private fun matchRuleset(
        rules: CompiledRuleBucket,
        url: String,
        host: String?,
        pageHost: String?,
        isThirdParty: Boolean,
        resourceType: String
    ): MatchResult? {
        if (host != null && (rules.domains.isNotEmpty() || rules.domainPathRules.isNotEmpty())) {
            var candidate: String? = host
            while (candidate != null && candidate.contains('.')) {
                val exactDomainRule = rules.domains[candidate]
                if (exactDomainRule != null) {
                    return MatchResult(exactDomainRule, "domain")
                }
                val pathRules = rules.domainPathRules[candidate]
                if (pathRules != null) {
                    for (rule in pathRules) {
                        if (matchesOptions(rule, pageHost, isThirdParty, resourceType) &&
                            (rule.pattern.isEmpty() || matchesPattern(url, rule))
                        ) {
                            return MatchResult(rule.rule, "domain_path")
                        }
                    }
                }
                val dot = candidate.indexOf('.')
                candidate = if (dot >= 0 && dot < candidate.lastIndex) {
                    candidate.substring(dot + 1)
                } else {
                    null
                }
            }
        }

        for (rule in rules.substringRules) {
            if (!matchesOptions(rule, pageHost, isThirdParty, resourceType)) continue
            if (matchesPattern(url, rule)) {
                return MatchResult(rule.rule, "url_pattern")
            }
        }
        return null
    }

    private fun matchesOptions(
        rule: ParsedRule,
        pageHost: String?,
        isThirdParty: Boolean,
        resourceType: String
    ): Boolean {
        if (rule.thirdPartyOnly && !isThirdParty) return false
        if (rule.firstPartyOnly && isThirdParty) return false
        if (rule.allowedDomains.isNotEmpty()) {
            if (pageHost == null) return false
            val matches = rule.allowedDomains.any { pageHost == it || pageHost.endsWith(".$it") }
            if (!matches) return false
        }
        if (rule.resourceTypes.isNotEmpty() && resourceType.isNotEmpty() && resourceType != "other") {
            if (resourceType !in rule.resourceTypes) return false
        }
        return true
    }

    private fun matchesPattern(url: String, rule: ParsedRule): Boolean {
        val segments = rule.wildcardSegments
        if (segments.isEmpty()) return url.contains(rule.pattern)
        var searchFrom = 0
        for (segment in segments) {
            if (segment.isEmpty()) continue
            val idx = url.indexOf(segment, searchFrom)
            if (idx < 0) return false
            searchFrom = idx + segment.length
        }
        return true
    }

    private fun parseRuleLine(rawLine: String): ParsedRule? {
        val line = rawLine.trim()
        if (line.isEmpty()) return null
        if (line.startsWith("!") || line.startsWith("[")) return null
        // Skip cosmetic, procedural, and scriptlet injection lines in the network matcher.
        if (line.contains("##") || line.contains("#@#") || line.contains("#?#") ||
            line.contains("#$#") || line.contains("#%#")
        ) {
            return null
        }

        val isException = line.startsWith("@@")
        var body = if (isException) line.substring(2).trim() else line
        if (body.isEmpty()) return null

        // Skip raw regex rules (e.g. /^https?:\/\/.../) while preserving plain path patterns like /pagead/.
        if (body.length > 2 && body.startsWith("/") && body.endsWith("/")) {
            val inner = body.substring(1, body.lastIndex)
            val looksLikeRegex = inner.any { it in "\\^$+?()[]{}|" } || inner.contains(".*")
            if (looksLikeRegex) return null
        }

        var thirdPartyOnly = false
        var firstPartyOnly = false
        val allowedDomains = mutableSetOf<String>()
        val resourceTypes = mutableSetOf<String>()

        val optionIdx = body.lastIndexOf('$')
        if (optionIdx > 0) {
            val optionsPart = body.substring(optionIdx + 1).lowercase(Locale.US)
            body = body.substring(0, optionIdx)
            for (rawOpt in optionsPart.split(",")) {
                val opt = rawOpt.trim()
                when {
                    opt.isEmpty() -> Unit
                    opt == "third-party" || opt == "3p" -> thirdPartyOnly = true
                    opt == "~third-party" || opt == "first-party" || opt == "1p" -> firstPartyOnly = true
                    opt.startsWith("domain=") -> {
                        val domains = opt.removePrefix("domain=").split("|")
                        for (d in domains) {
                            val clean = d.trim()
                            if (clean.isNotEmpty() && !clean.startsWith("~")) {
                                allowedDomains.add(clean)
                            }
                        }
                    }
                    opt in SUPPORTED_TYPES -> resourceTypes.add(opt)
                }
            }
        }

        if (body.isEmpty()) return null
        val lowerBody = body.lowercase(Locale.US)

        // Domain anchor syntax: ||domain.com^ or ||domain.com/path^
        if (lowerBody.startsWith("||")) {
            val rest = lowerBody.removePrefix("||")
            val sepIndex = rest.indexOfFirst { it == '^' || it == '/' || it == '?' || it == '*' }
            val domainPart = if (sepIndex >= 0) rest.substring(0, sepIndex) else rest
            if (!isValidDomain(domainPart)) return null

            val remainder = if (sepIndex >= 0) rest.substring(sepIndex) else ""
            val cleanRemainder = remainder.trimEnd('^')
            return if (cleanRemainder.isEmpty()) {
                if (thirdPartyOnly || firstPartyOnly || allowedDomains.isNotEmpty() || resourceTypes.isNotEmpty()) {
                    // Option-scoped domain rule evaluated via domainPathRules.
                    ParsedRule(
                        rule = line,
                        isException = isException,
                        kind = RuleKind.DOMAIN_WITH_PATH,
                        domain = domainPart,
                        pattern = "",
                        wildcardSegments = emptyList(),
                        thirdPartyOnly = thirdPartyOnly,
                        firstPartyOnly = firstPartyOnly,
                        allowedDomains = allowedDomains,
                        resourceTypes = resourceTypes
                    )
                } else {
                    ParsedRule(
                        rule = line,
                        isException = isException,
                        kind = RuleKind.DOMAIN_ONLY,
                        domain = domainPart,
                        pattern = domainPart,
                        wildcardSegments = emptyList(),
                        thirdPartyOnly = false,
                        firstPartyOnly = false,
                        allowedDomains = emptySet(),
                        resourceTypes = emptySet()
                    )
                }
            } else {
                val pathNeedle = cleanRemainder.replace("^", "")
                if (pathNeedle.isEmpty()) return null
                ParsedRule(
                    rule = line,
                    isException = isException,
                    kind = RuleKind.DOMAIN_WITH_PATH,
                    domain = domainPart,
                    pattern = pathNeedle,
                    wildcardSegments = if (pathNeedle.contains("*")) pathNeedle.split("*") else emptyList(),
                    thirdPartyOnly = thirdPartyOnly,
                    firstPartyOnly = firstPartyOnly,
                    allowedDomains = allowedDomains,
                    resourceTypes = resourceTypes
                )
            }
        }

        // General URL path/parameter substring rule (e.g. /pagead/, ad_type=, &adformat=, ptracking)
        val cleanPattern = lowerBody.trimStart('|').trimEnd('^', '|').replace("^", "")
        if (cleanPattern.length < 3) return null
        // Skip overly generic single tokens that contain only wildcards/punctuation.
        if (cleanPattern.none { it.isLetterOrDigit() }) return null

        return ParsedRule(
            rule = line,
            isException = isException,
            kind = RuleKind.URL_SUBSTRING,
            domain = null,
            pattern = cleanPattern,
            wildcardSegments = if (cleanPattern.contains("*")) cleanPattern.split("*") else emptyList(),
            thirdPartyOnly = thirdPartyOnly,
            firstPartyOnly = firstPartyOnly,
            allowedDomains = allowedDomains,
            resourceTypes = resourceTypes
        )
    }

    private fun isValidDomain(domain: String): Boolean {
        if (domain.length < 3 || !domain.contains('.')) return false
        if (domain.startsWith('.') || domain.endsWith('.')) return false
        return domain.all { it.isLetterOrDigit() || it == '.' || it == '-' }
    }

    private fun extractHost(url: String): String? {
        if (url.isBlank()) return null
        return try {
            val uri = URI(url)
            uri.host?.lowercase(Locale.US)?.trimEnd('.')
        } catch (_: Exception) {
            // Fallback lightweight parser for URLs containing unescaped query characters.
            val afterScheme = url.substringAfter("://", missingDelimiterValue = "")
            if (afterScheme.isEmpty()) return null
            afterScheme.substringBefore('/').substringBefore('?').substringBefore(':')
                .lowercase(Locale.US)
                .takeIf { it.contains('.') }
        }
    }

    private fun isSameSite(hostA: String, hostB: String): Boolean {
        if (hostA == hostB) return true
        val rootA = hostA.split('.').takeLast(2).joinToString(".")
        val rootB = hostB.split('.').takeLast(2).joinToString(".")
        return rootA == rootB
    }

    private enum class RuleKind { DOMAIN_ONLY, DOMAIN_WITH_PATH, URL_SUBSTRING }

    private data class MatchResult(val rule: String, val reason: String)

    private data class ParsedRule(
        val rule: String,
        val isException: Boolean,
        val kind: RuleKind,
        val domain: String?,
        val pattern: String,
        val wildcardSegments: List<String>,
        val thirdPartyOnly: Boolean,
        val firstPartyOnly: Boolean,
        val allowedDomains: Set<String>,
        val resourceTypes: Set<String>
    )

    private class RuleBucketBuilder {
        val domains = HashMap<String, String>()
        val domainPathRules = HashMap<String, MutableList<ParsedRule>>()
        val substringRules = ArrayList<ParsedRule>()

        fun build() = CompiledRuleBucket(
            domains = domains,
            domainPathRules = domainPathRules,
            substringRules = substringRules
        )
    }

    private data class CompiledRuleBucket(
        val domains: Map<String, String> = emptyMap(),
        val domainPathRules: Map<String, List<ParsedRule>> = emptyMap(),
        val substringRules: List<ParsedRule> = emptyList()
    )

    private data class CompiledFilterSet(
        val allowRules: CompiledRuleBucket = CompiledRuleBucket(),
        val blockRules: CompiledRuleBucket = CompiledRuleBucket(),
        val totalRules: Int = 0
    ) {
        companion object {
            val EMPTY = CompiledFilterSet()
        }
    }

    companion object {
        private val SUPPORTED_TYPES = setOf(
            "script",
            "xmlhttprequest",
            "image",
            "media",
            "subdocument",
            "stylesheet",
            "font"
        )
    }
}
