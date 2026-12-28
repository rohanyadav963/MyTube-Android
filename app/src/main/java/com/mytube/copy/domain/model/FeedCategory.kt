package com.mytube.copy.domain.model

object FeedCategory {
    const val ALL = "All"
    const val TECH = "Tech"
    const val GAMING = "Gaming"
    const val MUSIC = "Music"
    const val LIVE = "Live"
    const val PODCASTS = "Podcasts"
    const val RECENTLY_UPLOADED = "Recently Uploaded"
    const val SUBSCRIPTIONS = "Subscriptions"

    val homeCategories = listOf(
        ALL,
        TECH,
        GAMING,
        MUSIC,
        LIVE,
        PODCASTS,
        RECENTLY_UPLOADED
    )
}
