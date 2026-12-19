/**
 * Alya Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */

package com.alya.music.lyrics

import android.content.Context
import com.alya.music.betterlyrics.TTMLParser
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.text.Normalizer
import timber.log.Timber

@Serializable
internal data class LrcRedSearchResponse(
    val hits: List<LrcRedTrack> = emptyList(),
)

@Serializable
internal data class LrcRedTrack(
    val isrc: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val duration: Double = 0.0,
)

internal object LrcRedMatcher {
    private val isrcPattern = Regex("^[A-Z]{2}[A-Z0-9]{3}\\d{7}$")
    private val versionMarker = Regex(
        "\\([^)]*(remaster|album version|mono|stereo)[^)]*\\)|\\[[^]]*(remaster|album version|mono|stereo)[^]]*\\]",
        RegexOption.IGNORE_CASE,
    )

    fun selectBest(
        tracks: List<LrcRedTrack>,
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int,
    ): LrcRedTrack? {
        val expectedDuration = durationSeconds.takeIf { it > 0 }?.toDouble() ?: 0.0
        return tracks
            .asSequence()
            .filter { it.isrc.trim().uppercase().matches(isrcPattern) }
            .map { it to score(it, title, artist, album.orEmpty(), expectedDuration) }
            .filter { it.second >= 0.70 }
            .maxByOrNull { it.second }
            ?.first
    }

    internal fun score(
        track: LrcRedTrack,
        title: String,
        artist: String,
        album: String,
        expectedDuration: Double,
    ): Double {
        val sourceTitle = normalize(title)
        val sourceArtist = normalize(artist)
        val candidateTitle = normalize(track.title)
        val candidateArtist = normalize(track.artist)
        if (sourceTitle.isEmpty() || sourceArtist.isEmpty() ||
            candidateTitle.isEmpty() || candidateArtist.isEmpty()
        ) return 0.0

        val artistOverlap = tokenOverlap(sourceArtist, candidateArtist)
        val artistCompatible = sourceArtist == candidateArtist ||
            sourceArtist.contains(candidateArtist) || candidateArtist.contains(sourceArtist) ||
            artistOverlap >= 0.5
        if (!artistCompatible) return 0.0

        var score = when {
            sourceTitle == candidateTitle -> 0.60
            else -> tokenOverlap(sourceTitle, candidateTitle) * 0.35
        }
        score += when {
            sourceArtist == candidateArtist -> 0.30
            sourceArtist.contains(candidateArtist) || candidateArtist.contains(sourceArtist) -> 0.20
            else -> artistOverlap * 0.20
        }

        if (expectedDuration > 0 && track.duration > 0) {
            val difference = kotlin.math.abs(track.duration - expectedDuration)
            val tolerance = maxOf(4.0, expectedDuration * 0.02)
            if (difference > tolerance) return 0.0
            score += when {
                difference <= 2.0 -> 0.15
                difference <= 5.0 -> 0.10
                else -> 0.05
            }
        }

        if (album.isNotBlank() && normalize(album) == normalize(track.album)) {
            score += 0.05
        }
        return score
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(versionMarker, " ")
            .replace("ø", "o")
            .replace("ł", "l")
            .replace("đ", "d")
            .replace("ð", "d")
            .replace("þ", "th")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun tokenOverlap(a: String, b: String): Double {
        val left = a.split(' ').filter(String::isNotBlank).toSet()
        val right = b.split(' ').filter(String::isNotBlank).toSet()
        if (left.isEmpty() || right.isEmpty()) return 0.0
        return left.intersect(right).size.toDouble() / left.union(right).size
    }
}

/**
 * lrc.red supplies TTML timelines with word-level spans. Candidate selection is
 * deliberately strict: title, artist and recording duration must identify the
 * same edition before its timestamps are allowed into the player.
 */
object LrcRedLyricsProvider : LyricsProvider {
    override val name = "LrcRed"
    private const val BASE_URL = "https://lrc.red"

    private val requestMutex = Mutex()
    private var lastRequestAtNanos = 0L

    private val client by lazy {
        HttpClient(CIO) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; isLenient = true })
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 12_000
                connectTimeoutMillis = 8_000
                socketTimeoutMillis = 12_000
            }
            expectSuccess = false
        }
    }

    override fun isEnabled(context: Context): Boolean = true

    /** True only when this local file has a valid embedded ISRC. */
    fun hasEmbeddedIsrc(context: Context, id: String): Boolean =
        LocalIsrcReader.read(context, id).isNotBlank()

    override suspend fun getLyrics(
        context: Context,
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = runCatching {
        require(title.isNotBlank() && artist.isNotBlank()) {
            "Missing title or artist for lrc.red lookup"
        }

        val embeddedIsrc = LocalIsrcReader.read(context, id)
        val directLyrics = embeddedIsrc.takeIf { it.isNotBlank() }?.let { isrc ->
            runCatching { fetchTtml(isrc, duration) }.getOrNull()
        }
        if (!directLyrics.isNullOrBlank()) {
            Timber.tag("LrcRed").i("Accepted direct ISRC TTML for $title — $artist (ISRC $embeddedIsrc)")
            return@runCatching directLyrics
        }

        // Streaming tracks and local files without an embedded ISRC use the
        // same strict metadata fallback as TimeLyr's findBest() path.
        val search = serializedGet("$BASE_URL/search.json") {
            parameter("q", "$artist $title")
            header("Accept", "application/json")
            header("User-Agent", "Alya/lyrics (https://github.com/riy4nk/alya)")
        }
        if (search.status != HttpStatusCode.OK) {
            throw IllegalStateException("lrc.red search returned HTTP ${search.status.value}")
        }

        val candidates = search.body<LrcRedSearchResponse>().hits
        val selected = LrcRedMatcher.selectBest(candidates, title, artist, album, duration)
            ?: throw IllegalStateException("No sufficiently close lrc.red track match")
        val lyrics = fetchTtml(selected.isrc.trim().uppercase(), duration)
        Timber.tag("LrcRed").i("Accepted metadata-matched TTML for $title — $artist (ISRC ${selected.isrc})")
        lyrics
    }

    /** lrc.red requests are spaced to avoid bursts when multiple songs are queried. */
    private suspend fun serializedGet(
        url: String,
        block: HttpRequestBuilder.() -> Unit,
    ): HttpResponse = requestMutex.withLock {
        val now = System.nanoTime()
        val minimumInterval = 200_000_000L
        val waitNanos = minimumInterval - (now - lastRequestAtNanos)
        if (lastRequestAtNanos != 0L && waitNanos > 0L) {
            delay((waitNanos / 1_000_000L).coerceAtLeast(1L))
        }
        lastRequestAtNanos = System.nanoTime()
        client.get(url, block)
    }

    private suspend fun fetchTtml(isrc: String, durationSeconds: Int): String {
        val response = serializedGet("$BASE_URL/s/$isrc.ttml") {
            header("Accept", "application/ttml+xml, application/xml, text/xml")
            header("User-Agent", "Alya/lyrics (https://github.com/riy4nk/alya)")
        }
        if (response.status != HttpStatusCode.OK) {
            throw IllegalStateException("lrc.red TTML returned HTTP ${response.status.value}")
        }

        val ttml = response.bodyAsText()
        require(ttml.contains("<tt", ignoreCase = true) || ttml.contains("<?xml", ignoreCase = true)) {
            "lrc.red response is not TTML"
        }

        val lines = TTMLParser.parseTTML(ttml)
        require(lines.isNotEmpty()) { "lrc.red returned no parseable lyric lines" }

        val maxTimestamp = lines.maxOfOrNull { line ->
            maxOf(line.startTime, line.words.maxOfOrNull { it.endTime } ?: line.startTime)
        } ?: 0.0
        require(maxTimestamp > 0.0) { "lrc.red TTML has no usable timestamps" }

        val expectedSeconds = durationSeconds.takeIf { it > 0 }?.toDouble() ?: 0.0
        if (expectedSeconds > 0) {
            val tolerance = maxOf(4.0, expectedSeconds * 0.02)
            require(maxTimestamp <= expectedSeconds + tolerance) {
                "lrc.red lyric timeline exceeds the playing track duration"
            }
        }

        val lrc = TTMLParser.toLRC(lines).trim()
        require(lrc.isNotBlank()) { "lrc.red TTML conversion produced empty lyrics" }
        return lrc
    }
}
