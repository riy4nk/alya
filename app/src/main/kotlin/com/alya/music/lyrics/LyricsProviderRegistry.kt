/**
 * Alya Project (C) 2026
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */

package com.alya.music.lyrics

object LyricsProviderRegistry {
    private val providerMap = mapOf(
        "BetterLyrics" to BetterLyricsProvider,
        "LrcRed" to LrcRedLyricsProvider,
        "Paxsenix" to PaxsenixLyricsProvider,
        "LrcLib" to LrcLibLyricsProvider,
        "KuGou" to KuGouLyricsProvider,
        "LyricsPlus" to LyricsPlusProvider,
        "YouTubeSubtitle" to YouTubeSubtitleLyricsProvider,
        "YouTube" to YouTubeLyricsProvider,
    )

    val providerNames = providerMap.keys.toList()

    fun getProviderByName(name: String): LyricsProvider? = providerMap[name]

    fun getProviderName(provider: LyricsProvider): String? =
        providerMap.entries.find { it.value == provider }?.key

    fun deserializeProviderOrder(orderString: String): List<String> {
        if (orderString.isBlank()) {
            return getDefaultProviderOrder()
        }
        val savedOrder = orderString.split(",").map { it.trim() }.filter { it in providerNames }.distinct()
        // Keep the requested primary source order on both new and existing installs.
        // Preserve the user's order for all remaining providers, then append new ones.
        val primaryOrder = listOf("LrcRed", "Paxsenix", "BetterLyrics")
        return primaryOrder +
            savedOrder.filterNot { it in primaryOrder } +
            providerNames.filterNot { it in savedOrder || it in primaryOrder }
    }

    fun serializeProviderOrder(providers: List<String>): String {
        return providers.filter { it in providerNames }.joinToString(",")
    }

    // Primary order: LrcRed first, then Paxsenix and Better Lyrics as fallbacks.
    // Remaining providers are retained as lower-priority alternatives.
    fun getDefaultProviderOrder(): List<String> = listOf(
        "LrcRed",
        "Paxsenix",
        "BetterLyrics",
        "LrcLib",
        "YouTubeSubtitle",
        "YouTube",
        "KuGou",
        "LyricsPlus",
    )

    fun getOrderedProviders(orderString: String): List<LyricsProvider> {
        val order = deserializeProviderOrder(orderString)
        return order.mapNotNull { getProviderByName(it) }
    }
}
