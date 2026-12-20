package com.alya.lrclib.models

import kotlinx.serialization.Serializable
import java.text.Normalizer
import kotlin.math.abs

@Serializable
data class Track(
    val id: Int,
    val trackName: String,
    val artistName: String,
    val duration: Double,
    val plainLyrics: String?,
    val syncedLyrics: String?,
)

internal fun List<Track>.bestMatchingFor(duration: Int): Track? =
    bestMatchingFor(duration, null, null)

internal fun List<Track>.bestMatchingFor(
    duration: Int,
    trackName: String?,
    artistName: String?,
): Track? {
    if (isEmpty()) return null
    val candidates = filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
    if (candidates.isEmpty()) return null

    if (duration <= 0) {
        return candidates
            .map { it to metadataScore(it, trackName, artistName) }
            .filter { it.second >= 0.68 }
            .sortedWith(compareByDescending<Pair<Track, Double>> { it.second }.thenByDescending { !it.first.syncedLyrics.isNullOrBlank() })
            .firstOrNull()?.first
    }

    // Keep duration as a hard guard against selecting another recording/version.
    val tolerance = maxOf(5, (duration * 0.02).toInt())
    return candidates
        .mapNotNull { track ->
            val delta = abs(track.duration - duration)
            if (delta > tolerance) return@mapNotNull null
            val metadata = metadataScore(track, trackName, artistName)
            // A near-duration candidate with unrelated metadata must never win.
            if (metadata < 0.62) return@mapNotNull null
            val durationScore = 1.0 - (delta / tolerance.coerceAtLeast(1))
            val syncBonus = if (!track.syncedLyrics.isNullOrBlank()) 0.04 else 0.0
            track to (metadata * 0.78 + durationScore * 0.18 + syncBonus)
        }
        .sortedByDescending { it.second }
        .firstOrNull()?.first
}

internal fun List<Track>.bestMatchingForRelaxed(duration: Int): Track? =
    bestMatchingFor(duration, null, null)

private fun metadataScore(track: Track, title: String?, artist: String?): Double {
    val titleScore = title?.takeIf { it.isNotBlank() }?.let { similarity(it, track.trackName) } ?: 0.5
    val artistScore = artist?.takeIf { it.isNotBlank() }?.let { similarity(it, track.artistName) } ?: 0.5
    return titleScore * 0.65 + artistScore * 0.35
}

private fun similarity(left: String, right: String): Double {
    val a = normalize(left)
    val b = normalize(right)
    if (a.isEmpty() || b.isEmpty()) return 0.0
    if (a == b) return 1.0
    val aTokens = a.split(' ').toSet()
    val bTokens = b.split(' ').toSet()
    val union = aTokens union bTokens
    val overlap = if (union.isEmpty()) 0.0 else (aTokens intersect bTokens).size.toDouble() / union.size
    val contains = if (a.contains(b) || b.contains(a)) 0.82 else 0.0
    return maxOf(contains, overlap, 1.0 - levenshtein(a, b).toDouble() / maxOf(a.length, b.length))
}

private fun normalize(value: String): String =
    Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("\\([^)]*(live|remaster|version|edit|mono|stereo|feat\\.?)[^)]*\\)", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun levenshtein(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val current = IntArray(b.length + 1)
        current[0] = i + 1
        for (j in b.indices) {
            current[j + 1] = minOf(
                current[j] + 1,
                previous[j + 1] + 1,
                previous[j] + if (a[i] == b[j]) 0 else 1,
            )
        }
        previous = current
    }
    return previous[b.length]
}
