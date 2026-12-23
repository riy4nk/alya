package com.alya.music.ui.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.LruCache
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import coil3.compose.AsyncImage
import com.alya.innertube.YouTube
import com.alya.innertube.videoart.VideoArtFinder
import com.alya.innertube.videoart.VideoArtSong
import com.alya.innertube.videoart.VideoArtText
import com.alya.music.R
import com.alya.music.constants.VideoOnMobileKey
import com.alya.music.models.MediaMetadata
import com.alya.music.playback.PlayerConnection
import com.alya.music.ui.component.DefaultDialog
import com.alya.music.utils.YTPlayerUtils
import com.alya.music.utils.dataStore
import com.alya.music.utils.rememberPreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import timber.log.Timber
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max

/**
 * The video that goes behind a song in the Video player.
 *
 * [synced] when it follows the song second by second: the song is the video itself, or the
 * official video is the same length. Otherwise it is a different cut — a longer opening, a
 * shorter edit — and it runs on its own as a moving picture for the song.
 */
data class SongVideo(
    val videoId: String,
    val streamUrl: String,
    val synced: Boolean,
    val maxHeight: Int = 720,
)

/** Looked up once per song and remembered, a song with no video included. */
private object SongVideos {
    private class Found(val video: SongVideo?, val at: Long)

    private val known = LruCache<String, Found>(200)

    /** Stream links stop working after a few hours, so an answer is trusted for less than that. */
    private const val KEEP_MS = 3 * 60 * 60 * 1000L

    /** "No video" may only mean the connection dropped, so that is asked again soon. */
    private const val KEEP_NONE_MS = 2 * 60 * 1000L

    /** How far apart a song and its video may be in length and still be the same cut. */
    private const val SAME_CUT_SECONDS = 3

    /** How many YouTube Music results are looked through for the song's own music video. */
    private const val CANDIDATES = VideoArtFinder.MUSIC_CANDIDATES

    /** How many everyday YouTube results are looked through when YouTube Music has none. */
    private const val WEB_CANDIDATES = VideoArtFinder.WEB_CANDIDATES

    /**
     * Lookups run on their own, not on the screen asking: the player lays itself out again as it
     * opens, and an answer cut short there would otherwise be taken for "no video". The preview
     * and the player asking at once share one lookup.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pending = HashMap<String, Deferred<SongVideo?>>()

    suspend fun forSong(song: MediaMetadata, maxHeight: Int): SongVideo? {
        val key = "${song.id}@$maxHeight"
        known.get(key)?.let { found ->
            val age = SystemClock.elapsedRealtime() - found.at
            if (age < if (found.video == null) KEEP_NONE_MS else KEEP_MS) return found.video
        }
        val lookup =
            synchronized(pending) {
                pending.getOrPut(key) {
                    scope.async {
                        val found = runCatching { find(song, maxHeight) }.getOrNull()
                        known.put(key, Found(found, SystemClock.elapsedRealtime()))
                        synchronized(pending) { pending.remove(key) }
                        found
                    }
                }
            }
        return lookup.await()
    }

    private suspend fun find(song: MediaMetadata, maxHeight: Int): SongVideo? {
        // A song that is itself a video already is the picture to show, and its own sound.
        if (song.isVideoSong) {
            val url = YTPlayerUtils.videoWithAudioStreamUrl(song.id, maxHeight = maxHeight) ?: return null
            return SongVideo(song.id, url, synced = true, maxHeight = maxHeight)
        }

        // Otherwise the song's own music video — a fan upload, a live show or a lyric video is not
        // the song's picture. YouTube Music's official videos first, then everyday YouTube, then
        // the artist's own lyric video as a last resort (VideoArtFinder has the rules).
        if (song.title.isBlank()) return null
        val length = song.duration.coerceAtLeast(0)
        val found =
            VideoArtFinder.find(
                VideoArtSong(
                    title = song.title,
                    artists = VideoArtText.splitArtists(song.artists.map { it.name }),
                    length = length,
                ),
                // No answer from YouTube Music may only mean the connection dropped: that is "no
                // video" for now, and asked again soon.
                musicSearch = { query -> YouTube.videoArtMusicRows(query).getOrThrow() },
                // Everyday YouTube failing still leaves the lyric video YouTube Music found.
                webSearch = { query ->
                    YouTube.videoArtWebRows(query).getOrElse { e ->
                        Timber.tag("VideoArt").w(e, "everyday YouTube search failed for ${song.id}")
                        emptyList()
                    }
                },
                musicCandidates = CANDIDATES,
                webCandidates = WEB_CANDIDATES,
            )
        val pick =
            found.pick ?: run {
                Timber.tag("VideoArt").d("no video for ${song.id}: ${found.notes.joinToString("; ")}")
                return null
            }
        // The same cut as the song follows it in step; a different cut — a longer opening, a
        // shorter edit — runs on its own.
        val synced = length > 0 && pick.length > 0 && abs(pick.length - length) <= SAME_CUT_SECONDS
        val url = YTPlayerUtils.videoWithAudioStreamUrl(pick.videoId, maxHeight = maxHeight) ?: return null
        Timber.tag("VideoArt").d(
            "video for ${song.id}: ${pick.videoId} via ${pick.source.name.lowercase()} " +
                "(${pick.length}s for a ${song.duration}s song), ${if (synced) "in step" else "on its own"}",
        )
        return SongVideo(pick.videoId, url, synced = synced, maxHeight = maxHeight)
    }
}

/**
 * The song's video, when there is one and it is worth the data.
 *
 * A video is far heavier than a picture: on mobile data it comes in a smaller size, and not at all
 * while "save data on mobile" is on — the still artwork shows instead.
 */
@Composable
fun rememberSongVideo(song: MediaMetadata?): SongVideo? {
    val onMobile = rememberOnMobileData()
    val (videoOnMobile) = rememberPreference(VideoOnMobileKey, defaultValue = false)
    val allowed = !onMobile || videoOnMobile
    // The size is settled when the video is looked up and then left alone. Asking again at a new
    // size every time the connection changed fetched a different address for the same song, which
    // put the picture back to the artwork and started it over.
    return produceState<SongVideo?>(initialValue = null, song?.id, allowed) {
        // Leaving Wi-Fi without the switch on puts this back to nothing, which takes the video off
        // the screen and leaves the artwork — the song itself carries on either way.
        value = null
        if (!allowed) return@produceState
        song ?: return@produceState
        value = SongVideos.forSong(song, maxHeight = if (onMobile) MOBILE_HEIGHT else WIFI_HEIGHT)
    }.value
}

/**
 * How tall a video is asked for. Well below what a phone can show: the picture rides on the same
 * connection as the song, and a taller one buys detail nobody asked for at the song's expense.
 */
private const val MOBILE_HEIGHT = 360
private const val WIFI_HEIGHT = 480

/** Whether the phone is on a connection that charges by the megabyte, as it changes. */
@Composable
fun rememberOnMobileData(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }
    var reported by remember { mutableStateOf(manager.isActiveNetworkMetered) }
    var settled by remember { mutableStateOf(reported) }
    DisposableEffect(manager) {
        val watcher =
            object : ConnectivityManager.NetworkCallback() {
                private fun refresh() {
                    reported = manager.isActiveNetworkMetered
                }

                override fun onAvailable(network: Network) = refresh()

                override fun onLost(network: Network) = refresh()

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = refresh()
            }
        runCatching { manager.registerDefaultNetworkCallback(watcher) }
        onDispose { runCatching { manager.unregisterNetworkCallback(watcher) } }
    }
    // Android reports a connection changing far more often than it really changes — a signal
    // dipping, a network being checked. Acting on each one took the video off the screen and put
    // it back, so a change has to hold for a moment before it counts.
    LaunchedEffect(reported) {
        if (reported == settled) return@LaunchedEffect
        delay(NETWORK_SETTLE_MS)
        settled = reported
    }
    return settled
}

/** How long a change of connection must hold before the picture reacts to it. */
private const val NETWORK_SETTLE_MS = 4_000L

/**
 * Offered once, the first time the Video Art player meets mobile data: the artwork is showing
 * instead of the video, and this is where to say that videos may play on data after all. Closed
 * without turning it on, it is not offered again — the switch stays in Look and feel.
 */
@Composable
fun MobileDataVideoDialog(onDismiss: () -> Unit) {
    val (videoOnMobile, setVideoOnMobile) = rememberPreference(VideoOnMobileKey, defaultValue = false)
    DefaultDialog(
        onDismiss = onDismiss,
        buttons = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
        },
        title = { Text(stringResource(R.string.video_on_mobile_title)) },
    ) {
        Text(
            text = stringResource(R.string.video_on_mobile_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.video_on_mobile_switch),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = videoOnMobile, onCheckedChange = setVideoOnMobile)
        }
    }
}

/**
 * What the picture is allowed to fetch.
 *
 * Telling the video to stop playing was not enough: a player that is paused keeps filling its
 * buffer, so the picture went on pulling data down the same line the song needed, and the song
 * stopped anyway. This refuses to load at all while the song is short of music, which is the only
 * thing that actually hands the connection back.
 */
@OptIn(UnstableApi::class)
private class PictureBuffer(
    private val songIsShort: () -> Boolean,
) : LoadControl {
    private val inner =
        DefaultLoadControl
            .Builder()
            .setBufferDurationsMs(VIDEO_MIN_MS, VIDEO_MAX_MS, VIDEO_START_MS, VIDEO_RESUME_MS)
            .setTargetBufferBytes(VIDEO_MAX_BYTES)
            .build()

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
        !songIsShort() && inner.shouldContinueLoading(parameters)

    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ): Boolean = false

    override fun onPrepared(playerId: PlayerId) = inner.onPrepared(playerId)

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection>,
    ) = inner.onTracksSelected(parameters, trackGroups, trackSelections)

    override fun onStopped(playerId: PlayerId) = inner.onStopped(playerId)

    override fun onReleased(playerId: PlayerId) = inner.onReleased(playerId)

    override fun getAllocator(playerId: PlayerId): Allocator = inner.getAllocator(playerId)

    override fun getBackBufferDurationUs(playerId: PlayerId): Long = inner.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean =
        inner.retainBackBufferFromKeyframe(playerId)

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
        inner.shouldStartPlayback(parameters)
}

/**
 * The Video design's picture, standing up: the song's video filling the top of the screen, fading
 * at its foot into [background], where the controls are. Until the video is moving — and for a
 * song without one — the artwork fills the same place.
 */
@Composable
fun VideoStage(
    song: MediaMetadata?,
    playerConnection: PlayerConnection,
    background: Color,
    modifier: Modifier = Modifier,
) {
    val video = rememberSongVideo(song)
    Box(modifier.clipToBounds()) {
        AsyncImage(
            model = song?.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        video?.let {
            key(it.streamUrl) { VideoArt(it, playerConnection, Modifier.fillMaxSize()) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        STAGE_FADE_FROM to Color.Transparent,
                        0.85f to background.copy(alpha = 0.85f),
                        1f to background,
                    ),
                ),
        )
    }
}

/** Where, down the picture, it starts fading into the page below. */
private const val STAGE_FADE_FROM = 0.5f

/**
 * The video, muted, filling the space the way the still artwork does and faded in over it once it
 * is on screen. The sound is always the song's own, from the player; this is only the picture, and
 * it stops whenever the app is out of sight.
 *
 * When [SongVideo.synced] it is kept to the song's position and follows every pause and seek.
 * Otherwise it starts about as far in as the song is, past the opening titles, and goes round
 * again for as long as the song plays.
 */
/**
 * Plays the selected cover video through the service's main player.
 *
 * The selected YouTube resource must contain both its own video and audio tracks. No silent
 * second player is created, so a moving cover can never be paired with the Music song's audio.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoArt(
    video: SongVideo,
    playerConnection: PlayerConnection,
    modifier: Modifier = Modifier,
) {
    var quality by remember(video.videoId) { mutableStateOf(ClassicVideoQuality.AUTO) }
    var scaling by remember(video.videoId) { mutableStateOf(ClassicVideoScaling.FIT) }
    val currentMediaId = playerConnection.player.currentMediaItem?.mediaId
    var startedForVideo by remember(video.videoId, currentMediaId) { mutableStateOf(false) }
    val serviceVideoActive by playerConnection.service.isVideoPlaybackActive.collectAsState()
    val videoModeAllowed by playerConnection.service.isVideoModeAllowed.collectAsState()

    LaunchedEffect(video.videoId, currentMediaId, quality, videoModeAllowed) {
        if (!videoModeAllowed) return@LaunchedEffect
        val expectedMediaId = currentMediaId ?: return@LaunchedEffect
        // The first Music → Video change always begins at 00:00. A quality change on the same
        // video keeps its current position instead of restarting the viewer's progress.
        val positionMs =
            if (startedForVideo && serviceVideoActive) {
                playerConnection.player.currentPosition.coerceAtLeast(0L)
            } else {
                0L
            }

        val streamUrl =
            if (quality == ClassicVideoQuality.AUTO) {
                video.streamUrl
            } else {
                withContext(Dispatchers.IO) {
                    YTPlayerUtils.videoWithAudioStreamUrl(
                        videoId = video.videoId,
                        maxHeight = video.maxHeight,
                        targetHeight = quality.targetHeight?.coerceAtMost(video.maxHeight),
                    )
                }
            }

        if (streamUrl.isNullOrBlank()) {
            Timber.tag("VideoArt").w("No muxed audio/video stream for ${video.videoId}; keeping Music artwork")
            return@LaunchedEffect
        }

        val started =
            playerConnection.service.playVideoForCurrentSong(
                expectedMediaId = expectedMediaId,
                streamUrl = streamUrl,
                positionMs = positionMs,
            )
        if (started) {
            startedForVideo = true
        } else {
            Timber.tag("VideoArt").w("Could not start the selected video for $expectedMediaId")
        }
    }

    // Leaving the Video design returns to the original Music item from its beginning. The service
    // restores the untouched queue item, so queue metadata and the song identity remain intact.
    DisposableEffect(playerConnection, video.videoId, currentMediaId) {
        onDispose {
            if (playerConnection.service.isVideoPlaybackActive.value) {
                playerConnection.service.restoreMusicAfterVideo(0L)
            }
        }
    }

    if (startedForVideo && serviceVideoActive) {
        ClassicCounterpartVideoSurface(
            player = playerConnection.player,
            resetKey = video.videoId,
            quality = quality,
            onQualityChange = { quality = it },
            scaling = scaling,
            onScalingChange = { scaling = it },
            modifier = modifier,
        )
    }
}

/**
 * How much of a frame's height, [pixels] being [width] by [height], is black band at the top and
 * again at the bottom, going by the thinner of the two. A label's logo or name printed in a band
 * leaves it a band. A frame dark almost all over says nothing either way, so it gives null.
 */
internal fun letterboxShare(pixels: IntArray, width: Int, height: Int): Float? {
    fun dark(row: Int) =
        (0 until width).count { x ->
            val colour = pixels[row * width + x]
            val red = colour shr 16 and 0xFF
            val green = colour shr 8 and 0xFF
            val blue = colour and 0xFF
            (red * 299 + green * 587 + blue * 114) / 1000 >= BAND_BRIGHTNESS
        } <= width * BAND_PRINT_SHARE
    var top = 0
    while (top < height / 2 && dark(top)) top++
    var bottom = 0
    while (bottom < height / 2 && dark(height - 1 - bottom)) bottom++
    val share = minOf(top, bottom).toFloat() / height
    return if (share > MAX_BANDS) null else share
}

/** Size of the frame taken to look for bands: plenty to find a band, cheap to read. */
private const val BAND_SAMPLE_WIDTH = 96
private const val BAND_SAMPLE_HEIGHT = 54

/** Brightness, out of 255, below which a pixel counts as band. */
private const val BAND_BRIGHTNESS = 24

/** How much of a band's row a logo or name printed in it may cover. */
private const val BAND_PRINT_SHARE = 0.25f

/** When the frames are looked at, each wait after the one before. */
private val BAND_LOOKS_MS = longArrayOf(300, 1200, 2000, 4000, 8000)

/** Bands thinner than this are left alone, and more than this is a dark scene, not a band. */
private const val MIN_BANDS = 0.04f
private const val MAX_BANDS = 0.22f

/**
 * How much of the song must be in hand before the picture may fetch anything at all. Below this
 * the video stops fetching and the connection is the music's.
 *
 * Generous on purpose. On a weak line the two together are more than the line can carry, so the
 * song's buffer drains while both are fetching; keeping this reserve means the song refills first
 * and the picture lives on what is left over.
 */
private const val SONG_SAFETY_MS = 45_000

/** How near its end a song's buffer has to reach to count as the whole song. */
private const val SONG_END_SLACK_MS = 1_000L

/** How many stumbles the picture is allowed before the artwork simply stays. */
private const val VIDEO_TRIES = 2

/** How long a stumbling picture is left alone before it is given another go. */
private const val VIDEO_RETRY_MS = 6_000L

/** How much music must be in hand before the picture is fetched at all. */
private const val SONG_READY_MS = 30_000

/** The picture holds seconds, not minutes: it must never be the reason a song runs dry. */
private const val VIDEO_MIN_MS = 5_000
private const val VIDEO_MAX_MS = 15_000
private const val VIDEO_START_MS = 500
private const val VIDEO_RESUME_MS = 1_500
private const val VIDEO_MAX_BYTES = 4 * 1024 * 1024

/** Label logos and title cards at the start of a video, skipped when it runs on its own. */
private const val OPENING_TITLES_MS = 6000L

/** Close enough to the sound that nobody could tell. */
private const val IN_STEP_MS = 80L

/** Further apart than this, the picture jumps to the song rather than catching up. */
private const val JUMP_BEYOND_MS = 2000L

/** The most a jump aims ahead of the song, however slow the connection. */
private const val MAX_LEAD_MS = 4000L
