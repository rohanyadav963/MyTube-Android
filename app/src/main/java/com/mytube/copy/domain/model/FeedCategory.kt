package com.mytube.copy.domain.model

object FeedCategory {
    const val ALL = "All"
    const val AI_LLMS = "AI & LLMs"
    const val CYBERSECURITY = "Cybersecurity"
    const val PROGRAMMING = "Programming"
    const val TECH_NEWS = "Tech News"
    const val TECH_PODCASTS = "Tech Podcasts"
    const val SUBSCRIPTIONS = "Subscriptions"

    val homeCategories = listOf(
        ALL,
        AI_LLMS,
        CYBERSECURITY,
        PROGRAMMING,
        TECH_NEWS,
        TECH_PODCASTS
    )

    /** Curated queries merged for the "All" Home Feed. */
    val curatedAllQueries = listOf(
        "artificial intelligence technology news",
        "cybersecurity ethical hacking tutorials",
        "software engineering system design"
    )
}
