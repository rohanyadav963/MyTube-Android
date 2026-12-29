package com.mytube.copy.data.scraper

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.VideoItem

/**
 * Tolerant, JVM-testable parser extracting [VideoItem] and [CommentItem] objects from
 * real YouTube `ytInitialData`, `/youtubei/v1/browse`, `/youtubei/v1/search`, and
 * DOM-fallback JSON payloads without crashing on schema drift.
 */
object YouTubeJsonParser {

    fun parseVideosFromInitialData(
        jsonText: String?,
        defaultCategory: String = FeedCategory.ALL
    ): List<VideoItem> {
        if (jsonText.isNullOrBlank()) return emptyList()
        val root = runCatching { JsonParser.parseString(jsonText) }.getOrNull() ?: return emptyList()
        val videos = LinkedHashMap<String, VideoItem>()
        collectVideos(root, defaultCategory, videos, depth = 0)
        return videos.values.toList()
    }

    fun parseCommentsFromInitialData(jsonText: String?): List<CommentItem> {
        if (jsonText.isNullOrBlank()) return emptyList()
        val root = runCatching { JsonParser.parseString(jsonText) }.getOrNull() ?: return emptyList()
        val comments = LinkedHashMap<String, CommentItem>()
        collectComments(root, comments, depth = 0)
        return comments.values.toList()
    }

    fun parseDurationToMs(duration: String): Long {
        val clean = duration.trim()
        if (clean.isEmpty() || clean.equals("LIVE", ignoreCase = true) || clean.equals("SHORTS", ignoreCase = true)) {
            return 0L
        }
        val parts = clean.split(":").mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1_000L
            3 -> (parts[0] * 3_600L + parts[1] * 60L + parts[2]) * 1_000L
            else -> 0L
        }
    }

    /**
     * Extracts the first valid pagination continuation token (`continuationCommand.token`
     * or `nextContinuationData.continuation`) from `/browse`, `/search`, or `ytInitialData`.
     */
    fun extractContinuationToken(jsonText: String?): String? {
        if (jsonText.isNullOrBlank()) return null
        val root = runCatching { JsonParser.parseString(jsonText) }.getOrNull() ?: return null
        return findFirstContinuationToken(root, depth = 0)
    }

    /**
     * Extracts the "Up next" continuation token specifically from `secondaryResults`
     * inside `/youtubei/v1/next` (falling back to any token inside `onResponseReceivedEndpoints`
     * for continuation pages) so we never grab the shorter comments continuation token.
     */
    fun extractRelatedContinuationToken(jsonText: String?): String? {
        if (jsonText.isNullOrBlank()) return null
        val root = runCatching { JsonParser.parseString(jsonText) }.getOrNull() ?: return null

        // First look strictly inside secondaryResults (initial /next response)
        val secondary = findObjectByKey(root, "secondaryResults", depth = 0)
        if (secondary != null) {
            val token = findFirstContinuationToken(secondary, depth = 0)
            if (!token.isNullOrBlank()) return token
        }

        // For continuation pages (onResponseReceivedEndpoints -> appendContinuationItemsAction),
        // pick the longest continuation token (related-video tokens are ~1-3 KB vs ~80 chars for comments).
        val allTokens = ArrayList<String>()
        collectAllContinuationTokens(root, allTokens, depth = 0)
        return allTokens.maxByOrNull { it.length }
    }

    private fun findObjectByKey(el: JsonElement?, key: String, depth: Int): JsonElement? {
        if (el == null || depth > 18) return null
        when {
            el.isJsonObject -> {
                val obj = el.asJsonObject
                if (obj.has(key)) return obj.get(key)
                for ((_, v) in obj.entrySet()) {
                    val found = findObjectByKey(v, key, depth + 1)
                    if (found != null) return found
                }
            }
            el.isJsonArray -> {
                for (child in el.asJsonArray) {
                    val found = findObjectByKey(child, key, depth + 1)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun findFirstContinuationToken(el: JsonElement?, depth: Int): String? {
        if (el == null || depth > 28) return null
        when {
            el.isJsonObject -> {
                val obj = el.asJsonObject
                obj.getAsJsonObjectOrNull("continuationCommand")
                    ?.getStringOrNull("token")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
                obj.getAsJsonObjectOrNull("nextContinuationData")
                    ?.getStringOrNull("continuation")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
                for ((_, v) in obj.entrySet()) {
                    val found = findFirstContinuationToken(v, depth + 1)
                    if (found != null) return found
                }
            }
            el.isJsonArray -> {
                for (child in el.asJsonArray) {
                    val found = findFirstContinuationToken(child, depth + 1)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun collectAllContinuationTokens(el: JsonElement?, out: MutableList<String>, depth: Int) {
        if (el == null || depth > 28 || out.size >= 20) return
        when {
            el.isJsonObject -> {
                val obj = el.asJsonObject
                obj.getAsJsonObjectOrNull("continuationCommand")
                    ?.getStringOrNull("token")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { out.add(it) }
                obj.getAsJsonObjectOrNull("nextContinuationData")
                    ?.getStringOrNull("continuation")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { out.add(it) }
                for ((_, v) in obj.entrySet()) {
                    collectAllContinuationTokens(v, out, depth + 1)
                }
            }
            el.isJsonArray -> {
                for (child in el.asJsonArray) {
                    collectAllContinuationTokens(child, out, depth + 1)
                }
            }
        }
    }

    data class ChannelOwnerMeta(
        val avatarUrl: String = "",
        val subscriberCount: String = ""
    )

    data class AccountProfileMeta(
        val displayName: String? = null,
        val avatarUrl: String? = null
    )

    fun parseWatchOwnerFromInitialData(jsonText: String?): ChannelOwnerMeta {
        if (jsonText.isNullOrBlank()) return ChannelOwnerMeta()
        val root = runCatching { JsonParser.parseString(jsonText) }.getOrNull() ?: return ChannelOwnerMeta()
        var avatar = ""
        var subs = ""

        fun walk(el: JsonElement?, depth: Int) {
            if (el == null || depth > 24 || (avatar.isNotBlank() && subs.isNotBlank())) return
            when {
                el.isJsonObject -> {
                    val obj = el.asJsonObject
                    obj.getAsJsonObjectOrNull("videoOwnerRenderer")?.let { owner ->
                        if (avatar.isBlank()) {
                            avatar = owner.getAsJsonObjectOrNull("thumbnail")
                                ?.extractFirstThumbnailUrl().orEmpty()
                        }
                        if (subs.isBlank()) {
                            subs = owner.extractText("subscriberCountText").orEmpty()
                        }
                    }
                    obj.getAsJsonObjectOrNull("slimOwnerRenderer")?.let { owner ->
                        if (avatar.isBlank()) {
                            avatar = owner.getAsJsonObjectOrNull("thumbnail")
                                ?.extractFirstThumbnailUrl().orEmpty()
                        }
                        if (subs.isBlank()) {
                            subs = owner.extractText("expandedSubtitle")
                                ?: owner.extractText("collapsedSubtitle")
                                ?: ""
                        }
                    }
                    for ((_, v) in obj.entrySet()) {
                        walk(v, depth + 1)
                    }
                }
                el.isJsonArray -> {
                    for (child in el.asJsonArray) walk(child, depth + 1)
                }
            }
        }

        walk(root, 0)
        return ChannelOwnerMeta(
            avatarUrl = normalizeImageUrl(avatar),
            subscriberCount = subs
        )
    }

    fun parseAccountProfileFromInitialData(jsonText: String?): AccountProfileMeta {
        if (jsonText.isNullOrBlank()) return AccountProfileMeta()
        val root = runCatching { JsonParser.parseString(jsonText) }.getOrNull() ?: return AccountProfileMeta()
        var name: String? = null
        var avatar: String? = null

        fun walk(el: JsonElement?, depth: Int) {
            if (el == null || depth > 18 || (!name.isNullOrBlank() && !avatar.isNullOrBlank())) return
            when {
                el.isJsonObject -> {
                    val obj = el.asJsonObject
                    obj.getAsJsonObjectOrNull("activeAccountHeaderRenderer")?.let { header ->
                        if (name.isNullOrBlank()) {
                            name = header.extractText("accountName")
                        }
                        if (avatar.isNullOrBlank()) {
                            avatar = header.getAsJsonObjectOrNull("accountPhoto")
                                ?.extractFirstThumbnailUrl()
                        }
                    }
                    obj.getAsJsonObjectOrNull("topbarMenuButtonRenderer")?.let { btn ->
                        if (avatar.isNullOrBlank()) {
                            avatar = btn.getAsJsonObjectOrNull("avatar")
                                ?.extractFirstThumbnailUrl()
                        }
                    }
                    obj.getAsJsonObjectOrNull("mobileTopbarRenderer")?.let { topbar ->
                        if (avatar.isNullOrBlank()) {
                            val candidate = topbar.getAsJsonObjectOrNull("topbarButtons")
                            if (candidate != null) walk(candidate, depth + 1)
                        }
                    }
                    // Direct fallback object from DOM JS extractor
                    if (name.isNullOrBlank()) {
                        obj.getStringOrNull("displayName")?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                    if (avatar.isNullOrBlank()) {
                        obj.getStringOrNull("avatarUrl")?.takeIf { it.isNotBlank() }?.let { avatar = it }
                    }
                    for ((_, v) in obj.entrySet()) {
                        walk(v, depth + 1)
                    }
                }
                el.isJsonArray -> {
                    for (child in el.asJsonArray) walk(child, depth + 1)
                }
            }
        }

        walk(root, 0)
        return AccountProfileMeta(
            displayName = name?.trim()?.takeIf { it.isNotBlank() },
            avatarUrl = avatar?.let { normalizeImageUrl(it) }?.takeIf { it.isNotBlank() }
        )
    }

    private fun normalizeImageUrl(raw: String): String {
        val clean = raw.trim()
        return when {
            clean.isEmpty() -> ""
            clean.startsWith("//") -> "https:$clean"
            else -> clean
        }
    }

    private fun collectVideos(
        element: JsonElement?,
        defaultCategory: String,
        out: MutableMap<String, VideoItem>,
        depth: Int
    ) {
        if (element == null || depth > 28) return
        when {
            element.isJsonObject -> {
                val obj = element.asJsonObject

                // Skip ad slots inside Innertube responses (Brave-style clean feed)
                if (obj.has("adSlotRenderer") || obj.has("promotedSparklesWebRenderer")) {
                    return
                }

                obj.getAsJsonObjectOrNull("lockupViewModel")?.let { lockup ->
                    parseLockupViewModel(lockup, defaultCategory)?.let { item ->
                        out.putIfAbsent(item.id, item)
                    }
                }
                obj.getAsJsonObjectOrNull("videoRenderer")?.let { renderer ->
                    parseStandardVideoRenderer(renderer, defaultCategory, isShort = false)?.let { item ->
                        out.putIfAbsent(item.id, item)
                    }
                }
                obj.getAsJsonObjectOrNull("videoWithContextRenderer")?.let { renderer ->
                    parseStandardVideoRenderer(renderer, defaultCategory, isShort = false)?.let { item ->
                        out.putIfAbsent(item.id, item)
                    }
                }
                obj.getAsJsonObjectOrNull("compactVideoRenderer")?.let { renderer ->
                    parseStandardVideoRenderer(renderer, defaultCategory, isShort = false)?.let { item ->
                        out.putIfAbsent(item.id, item)
                    }
                }
                obj.getAsJsonObjectOrNull("reelItemRenderer")?.let { renderer ->
                    parseStandardVideoRenderer(renderer, defaultCategory, isShort = true)?.let { item ->
                        out.putIfAbsent(item.id, item)
                    }
                }

                // Fallback for simplified DOM-extracted video objects
                if (obj.has("id") && obj.has("title") && obj.get("id").isJsonPrimitive &&
                    obj.get("title").isJsonPrimitive && !obj.has("videoRenderer")
                ) {
                    val id = obj.getStringOrNull("id").orEmpty()
                    val title = obj.getStringOrNull("title").orEmpty()
                    if (id.length in 8..16 && title.isNotBlank()) {
                        val duration = obj.getStringOrNull("duration").orEmpty()
                        val isLive = duration.equals("LIVE", ignoreCase = true)
                        out.putIfAbsent(
                            id,
                            VideoItem(
                                id = id,
                                title = title,
                                thumbnailUrl = obj.getStringOrNull("thumbnailUrl")
                                    ?: "https://i.ytimg.com/vi/$id/hq720.jpg",
                                duration = if (isLive) "LIVE" else duration,
                                viewsText = obj.getStringOrNull("viewsText").orEmpty().ifBlank { "YouTube" },
                                uploadedAt = obj.getStringOrNull("uploadedAt").orEmpty(),
                                channelId = obj.getStringOrNull("channelId") ?: "ch_$id",
                                channelName = obj.getStringOrNull("channelName").orEmpty().ifBlank { "YouTube Creator" },
                                channelAvatarUrl = obj.getStringOrNull("channelAvatarUrl").orEmpty(),
                                subscriberCount = "",
                                isLive = isLive,
                                isShort = obj.getBooleanOrFalse("isShort"),
                                description = "",
                                likeCount = 0L,
                                category = defaultCategory,
                                durationMs = parseDurationToMs(duration)
                            )
                        )
                    }
                }

                for ((_, value) in obj.entrySet()) {
                    collectVideos(value, defaultCategory, out, depth + 1)
                }
            }
            element.isJsonArray -> {
                for (child in element.asJsonArray) {
                    collectVideos(child, defaultCategory, out, depth + 1)
                }
            }
        }
    }

    private fun parseLockupViewModel(
        obj: JsonObject,
        defaultCategory: String
    ): VideoItem? {
        val contentType = obj.getStringOrNull("contentType").orEmpty()
        if (contentType.isNotEmpty() && !contentType.equals("LOCKUP_CONTENT_TYPE_VIDEO", ignoreCase = true)) {
            return null
        }
        val videoId = obj.getStringOrNull("contentId")?.trim().orEmpty()
        if (videoId.length < 8) return null

        val metaVm = obj.getAsJsonObjectOrNull("metadata")
            ?.getAsJsonObjectOrNull("lockupMetadataViewModel")
            ?: return null
        val title = metaVm.getAsJsonObjectOrNull("title")?.getStringOrNull("content")?.trim()
            ?: return null
        if (title.isBlank()) return null

        var channelName = "YouTube Creator"
        var viewsText = ""
        var uploadedAt = ""
        val rows = metaVm.getAsJsonObjectOrNull("metadata")
            ?.getAsJsonObjectOrNull("contentMetadataViewModel")
            ?.get("metadataRows")
        if (rows != null && rows.isJsonArray) {
            val rowArr = rows.asJsonArray
            if (rowArr.size() > 0 && rowArr[0].isJsonObject) {
                val parts = rowArr[0].asJsonObject.get("metadataParts")
                if (parts != null && parts.isJsonArray && parts.asJsonArray.size() > 0) {
                    val text = parts.asJsonArray[0].asJsonObject
                        .getAsJsonObjectOrNull("text")?.getStringOrNull("content")
                    if (!text.isNullOrBlank()) channelName = text.trim()
                }
            }
            if (rowArr.size() > 1 && rowArr[1].isJsonObject) {
                val parts = rowArr[1].asJsonObject.get("metadataParts")
                if (parts != null && parts.isJsonArray) {
                    val pArr = parts.asJsonArray
                    if (pArr.size() > 0 && pArr[0].isJsonObject) {
                        val vRaw = pArr[0].asJsonObject
                            .getAsJsonObjectOrNull("text")?.getStringOrNull("content").orEmpty().trim()
                        viewsText = if (vRaw.isNotEmpty() && !vRaw.contains("view", ignoreCase = true)) {
                            "$vRaw views"
                        } else vRaw
                    }
                    if (pArr.size() > 1 && pArr[1].isJsonObject) {
                        uploadedAt = pArr[1].asJsonObject
                            .getAsJsonObjectOrNull("text")?.getStringOrNull("content").orEmpty().trim()
                    }
                }
            }
        }

        val avatarUrl = metaVm.getAsJsonObjectOrNull("image")
            ?.getAsJsonObjectOrNull("decoratedAvatarViewModel")
            ?.getAsJsonObjectOrNull("avatar")
            ?.getAsJsonObjectOrNull("avatarViewModel")
            ?.getAsJsonObjectOrNull("image")
            ?.extractFirstSourceUrl()
            ?.let { normalizeImageUrl(it) }
            .orEmpty()

        val thumbVm = obj.getAsJsonObjectOrNull("contentImage")
            ?.getAsJsonObjectOrNull("thumbnailViewModel")
        var duration = ""
        val overlays = thumbVm?.get("overlays")
        if (overlays != null && overlays.isJsonArray) {
            for (ov in overlays.asJsonArray) {
                val badges = ov.takeIf { it.isJsonObject }?.asJsonObject
                    ?.getAsJsonObjectOrNull("thumbnailBottomOverlayViewModel")
                    ?.get("badges")
                if (badges != null && badges.isJsonArray && badges.asJsonArray.size() > 0) {
                    val badgeText = badges.asJsonArray[0].takeIf { it.isJsonObject }?.asJsonObject
                        ?.getAsJsonObjectOrNull("thumbnailBadgeViewModel")
                        ?.getStringOrNull("text")
                    if (!badgeText.isNullOrBlank()) {
                        duration = badgeText.trim()
                        break
                    }
                }
            }
        }
        val isLive = duration.equals("LIVE", ignoreCase = true)

        return VideoItem(
            id = videoId,
            title = title,
            thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hq720.jpg",
            duration = if (isLive) "LIVE" else duration,
            viewsText = viewsText,
            uploadedAt = uploadedAt,
            channelId = "ch_${channelName.lowercase().replace(" ", "_")}",
            channelName = channelName,
            channelAvatarUrl = avatarUrl,
            subscriberCount = "",
            isLive = isLive,
            isShort = false,
            description = "",
            likeCount = 0L,
            category = defaultCategory,
            publishedTimestamp = System.currentTimeMillis(),
            durationMs = if (isLive) 0L else parseDurationToMs(duration)
        )
    }

    private fun JsonObject.extractFirstSourceUrl(): String? {
        val sources = get("sources") ?: return null
        if (!sources.isJsonArray || sources.asJsonArray.size() == 0) return null
        val last = sources.asJsonArray.get(sources.asJsonArray.size() - 1)
        if (!last.isJsonObject) return null
        return last.asJsonObject.getStringOrNull("url")
    }

    private fun parseStandardVideoRenderer(
        obj: JsonObject,
        defaultCategory: String,
        isShort: Boolean
    ): VideoItem? {
        val videoId = obj.getStringOrNull("videoId")?.trim().orEmpty()
        if (videoId.length < 8) return null

        val title = obj.extractText("headline")
            ?: obj.extractText("title")
            ?: return null
        if (title.isBlank()) return null

        val lengthText = obj.extractText("lengthText")
            ?: obj.extractOverlayDuration()
            ?: ""

        val isLive = lengthText.equals("LIVE", ignoreCase = true) ||
            obj.hasLiveBadge()

        val channelName = obj.extractText("longBylineText")
            ?: obj.extractText("shortBylineText")
            ?: obj.extractText("ownerText")
            ?: "YouTube Creator"

        val channelId = obj.extractBrowseId("longBylineText")
            ?: obj.extractBrowseId("shortBylineText")
            ?: obj.extractBrowseId("ownerText")
            ?: "ch_${channelName.lowercase().replace(" ", "_")}"

        val viewsText = obj.extractText("viewCountText")
            ?: obj.extractText("shortViewCountText")
            ?: if (isLive) "Live now" else ""

        val uploadedAt = obj.extractText("publishedTimeText").orEmpty()

        val avatarUrl = obj.getAsJsonObjectOrNull("channelThumbnail")
            ?.extractFirstThumbnailUrl()
            ?: obj.getAsJsonObjectOrNull("channelThumbnailSupportedRenderers")
                ?.getAsJsonObjectOrNull("channelThumbnailWithLinkRenderer")
                ?.getAsJsonObjectOrNull("thumbnail")
                ?.extractFirstThumbnailUrl()
            ?: ""

        val highResThumb = "https://i.ytimg.com/vi/$videoId/hq720.jpg"
        val extractedThumb = obj.getAsJsonObjectOrNull("thumbnail")?.extractFirstThumbnailUrl()
        val finalThumb = if (!extractedThumb.isNullOrBlank() && extractedThumb.contains("hq720")) {
            extractedThumb
        } else {
            highResThumb
        }

        return VideoItem(
            id = videoId,
            title = title,
            thumbnailUrl = finalThumb,
            duration = if (isLive) "LIVE" else lengthText,
            viewsText = viewsText,
            uploadedAt = uploadedAt,
            channelId = channelId,
            channelName = channelName,
            channelAvatarUrl = avatarUrl,
            subscriberCount = "",
            isLive = isLive,
            isShort = isShort,
            description = obj.extractText("descriptionSnippet").orEmpty(),
            likeCount = 0L,
            category = defaultCategory,
            publishedTimestamp = System.currentTimeMillis(),
            durationMs = if (isLive) 0L else parseDurationToMs(lengthText)
        )
    }

    private fun collectComments(
        element: JsonElement?,
        out: MutableMap<String, CommentItem>,
        depth: Int
    ) {
        if (element == null || depth > 24) return
        when {
            element.isJsonObject -> {
                val obj = element.asJsonObject
                obj.getAsJsonObjectOrNull("commentRenderer")?.let { c ->
                    val id = c.getStringOrNull("commentId") ?: return@let
                    val text = c.extractText("contentText") ?: return@let
                    val author = c.extractText("authorText") ?: "@viewer"
                    val timeAgo = c.extractText("publishedTimeText").orEmpty()
                    val avatar = c.getAsJsonObjectOrNull("authorThumbnail")
                        ?.extractFirstThumbnailUrl().orEmpty()
                    val likes = c.extractText("voteCount")?.filter { it.isDigit() }?.toIntOrNull() ?: 0
                    val replies = c.getStringOrNull("replyCount")?.toIntOrNull() ?: 0
                    out.putIfAbsent(
                        id,
                        CommentItem(
                            id = id,
                            authorName = author,
                            authorAvatarUrl = avatar,
                            text = text,
                            timeAgo = timeAgo,
                            likeCount = likes,
                            replyCount = replies
                        )
                    )
                }
                for ((_, value) in obj.entrySet()) {
                    collectComments(value, out, depth + 1)
                }
            }
            element.isJsonArray -> {
                for (child in element.asJsonArray) {
                    collectComments(child, out, depth + 1)
                }
            }
        }
    }

    private fun JsonObject.getAsJsonObjectOrNull(key: String): JsonObject? {
        val el = get(key) ?: return null
        return if (el.isJsonObject) el.asJsonObject else null
    }

    private fun JsonObject.getStringOrNull(key: String): String? {
        val el = get(key) ?: return null
        return if (el.isJsonPrimitive) el.asString else null
    }

    private fun JsonObject.getBooleanOrFalse(key: String): Boolean {
        val el = get(key) ?: return false
        return if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) el.asBoolean else false
    }

    private fun JsonObject.extractText(key: String): String? {
        val el = get(key) ?: return null
        if (el.isJsonPrimitive) return el.asString
        if (!el.isJsonObject) return null
        val obj = el.asJsonObject
        obj.getStringOrNull("simpleText")?.let { return it }
        val runs = obj.get("runs")
        if (runs != null && runs.isJsonArray) {
            val joined = buildString {
                for (run in runs.asJsonArray) {
                    if (run.isJsonObject) {
                        run.asJsonObject.getStringOrNull("text")?.let { append(it) }
                    }
                }
            }.trim()
            if (joined.isNotEmpty()) return joined
        }
        return null
    }

    private fun JsonObject.extractBrowseId(key: String): String? {
        val runs = getAsJsonObjectOrNull(key)?.get("runs") ?: return null
        if (!runs.isJsonArray || runs.asJsonArray.size() == 0) return null
        val first = runs.asJsonArray.get(0)
        if (!first.isJsonObject) return null
        return first.asJsonObject
            .getAsJsonObjectOrNull("navigationEndpoint")
            ?.getAsJsonObjectOrNull("browseEndpoint")
            ?.getStringOrNull("browseId")
    }

    private fun JsonObject.extractFirstThumbnailUrl(): String? {
        val thumbnails = get("thumbnails") ?: return null
        if (!thumbnails.isJsonArray || thumbnails.asJsonArray.size() == 0) return null
        val last = thumbnails.asJsonArray.get(thumbnails.asJsonArray.size() - 1)
        if (!last.isJsonObject) return null
        return last.asJsonObject.getStringOrNull("url")
    }

    private fun JsonObject.extractOverlayDuration(): String? {
        val overlays = get("thumbnailOverlays") ?: return null
        if (!overlays.isJsonArray) return null
        for (item in overlays.asJsonArray) {
            if (!item.isJsonObject) continue
            val timeStatus = item.asJsonObject
                .getAsJsonObjectOrNull("thumbnailOverlayTimeStatusRenderer") ?: continue
            val text = timeStatus.extractText("text")
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    private fun JsonObject.hasLiveBadge(): Boolean {
        val badges = get("badges")
        if (badges != null && badges.isJsonArray) {
            for (b in badges.asJsonArray) {
                if (!b.isJsonObject) continue
                val style = b.asJsonObject
                    .getAsJsonObjectOrNull("metadataBadgeRenderer")
                    ?.getStringOrNull("style")
                if (style != null && style.contains("LIVE", ignoreCase = true)) return true
            }
        }
        val overlays = get("thumbnailOverlays")
        if (overlays != null && overlays.isJsonArray) {
            for (item in overlays.asJsonArray) {
                if (!item.isJsonObject) continue
                val style = item.asJsonObject
                    .getAsJsonObjectOrNull("thumbnailOverlayTimeStatusRenderer")
                    ?.getStringOrNull("style")
                if (style != null && style.equals("LIVE", ignoreCase = true)) return true
            }
        }
        return false
    }
}
