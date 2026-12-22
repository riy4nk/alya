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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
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
import com.alya.innertube.videoart.VideoArtSource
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
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import timber.log.Timber
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max

/**
 * A playable official video paired with its muxed audio/video stream.
 * Switching to it pauses the queue song; returning to Song restores the saved position.
 */
data class SongVideo(
    val videoId: String,
    val streamUrl: String?,
    val synced: Boolean,
)

/** Verified and explicitly selected live-performance alternative. */
data class LivePerformanceVideo(
    val videoId: String,
    val title: String,
    val channel: String,
    val length: Int,
    val streamUrl: String,
)

/** Looked up once per song and remembered, a song with no video included. */
private object SongVideos {
    private class Found(val video: SongVideo?, val at: Long)

    private val known = LruCache<String, Found>(200)

    /** Stream links stop working after a few hours, so an answer is trusted for less than that. */
    private const val KEEP_MS = 3 * 60 * 60 * 1000L

    /** "No video" may only mean the connection dropped, so that is asked again soon. */
    private const val KEEP_NONE_MS = 2 * 60 * 1000L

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

    private class FoundLive(val videos: List<LivePerformanceVideo>, val at: Long)
    private val knownLive = LruCache<String, FoundLive>(200)
    private val pendingLive = HashMap<String, Deferred<List<LivePerformanceVideo>>>()

    suspend fun liveForSong(song: MediaMetadata, maxHeight: Int): List<LivePerformanceVideo> {
        if (song.title.isBlank()) return emptyList()
        val key = "${song.id}@$maxHeight"
        knownLive.get(key)?.let { found ->
            val keep = if (found.videos.isEmpty()) KEEP_NONE_MS else KEEP_MS
            if (SystemClock.elapsedRealtime() - found.at < keep) return found.videos
        }
        val lookup = synchronized(pendingLive) {
            pendingLive.getOrPut(key) {
                scope.async {
                    val picks = VideoArtFinder.findLive(
                        VideoArtSong(
                            title = song.title,
                            artists = VideoArtText.splitArtists(song.artists.map { it.name }),
                            length = song.duration.coerceAtLeast(0),
                        ),
                        webSearch = { query ->
                            YouTube.videoArtLiveRows(query).getOrElse { error ->
                                Timber.tag("VideoArt").w(error, "live-performance search failed for ${song.id}")
                                emptyList()
                            }
                        },
                    )
                    val playable = mutableListOf<LivePerformanceVideo>()
                    // Stream resolution is suspend; use a normal coroutine loop rather than
                    // Sequence.mapNotNull, whose transform cannot call suspend functions.
                    for (pick in picks.take(3)) {
                        val url = try {
                            YTPlayerUtils.videoAudioStreamUrl(pick.videoId, maxHeight)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Timber.tag("VideoArt").w(error, "Could not resolve live stream for ${pick.videoId}")
                            null
                        }?.takeIf(String::isNotBlank) ?: continue
                        playable += LivePerformanceVideo(
                            videoId = pick.videoId,
                            title = pick.title,
                            channel = pick.channel.orEmpty(),
                            length = pick.length,
                            streamUrl = url,
                        )
                    }
                    knownLive.put(key, FoundLive(playable, SystemClock.elapsedRealtime()))
                    synchronized(pendingLive) { pendingLive.remove(key) }
                    playable
                }
            }
        }
        return lookup.await()
    }

    private suspend fun find(song: MediaMetadata, maxHeight: Int): SongVideo? {
        // If the queue item is already a video, reuse its own picture and soundtrack.
        if (song.isVideoSong) {
            val url = YTPlayerUtils.videoAudioStreamUrl(song.id, maxHeight)
            if (url.isNullOrBlank()) return null
            return SongVideo(song.id, url, synced = true)
        }

        // Otherwise resolve the official music-video alternative for this song. YouTube Music
        // marks its own OMV rows explicitly; if those rows are absent, the finder may return a
        // strongly verified artist-channel result (for example an official VEVO upload). Live
        // performances and lyric uploads are filtered separately and are never used here.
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
        // YouTube Music treats a song recording and its official music video as separate
        // sources. Their runtimes commonly differ because the video has an intro, outro,
        // transitions, or a different edit. Do not require a near-identical duration: trust
        // the YouTube Music Official Music Video classification plus artist/title matching.
        // Still reject lyric uploads and generic third-party results.
        if (pick.source !in setOf(VideoArtSource.OFFICIAL, VideoArtSource.SCORED)) {
            Timber.tag("VideoArt").d("rejecting non-official video for ${song.id}: ${pick.source}")
            return null
        }
        val synced = false
        // The selected video must supply both picture and sound; do not keep a muted picture-only
        // stream and silently continue using the separate song audio.
        val url = YTPlayerUtils.videoAudioStreamUrl(pick.videoId, maxHeight)
        if (url.isNullOrBlank()) {
            Timber.tag("VideoArt").w("No muxed audio/video stream for matched official video ${pick.videoId}")
            return null
        }
        Timber.tag("VideoArt").d(
            "official music video for ${song.id}: ${pick.videoId} " +
                "(${pick.length}s video for ${song.duration}s song); video soundtrack is used",
        )
        return SongVideo(pick.videoId, url, synced = synced)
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
private const val WIFI_HEIGHT = 720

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
 * Song / Video / Live mode content for the Classic player's cover frame.
 * Controls are placed above the cover; video content replaces only the cover artwork.
 */
/** Content slots that let Classic place mode controls above, and the chosen video inside, its cover. */
data class VideoStageContent(
    val modeControls: @Composable () -> Unit,
    val artworkOverlay: (@Composable BoxScope.() -> Unit)?,
)

@Composable
fun VideoStage(
    song: MediaMetadata?,
    playerConnection: PlayerConnection,
    modifier: Modifier = Modifier,
    isFullScreen: Boolean = false,
    onToggleFullScreen: () -> Unit = {},
    songContent: (@Composable (VideoStageContent) -> Unit)? = null,
) {
    var video by remember(song?.id) { mutableStateOf<SongVideo?>(null) }
    var findingVideo by remember(song?.id) { mutableStateOf(false) }
    var liveResults by remember(song?.id) { mutableStateOf<List<LivePerformanceVideo>>(emptyList()) }
    var liveLoading by remember(song?.id) { mutableStateOf(false) }
    var showLivePicker by remember(song?.id) { mutableStateOf(false) }
    var showMobileDataDialog by remember(song?.id) { mutableStateOf(false) }
    var videoLookupMessage by remember(song?.id) { mutableStateOf<String?>(null) }
    val onMobile = rememberOnMobileData()
    val (videoOnMobile) = rememberPreference(VideoOnMobileKey, defaultValue = false)
    val videoAllowed = !onMobile || videoOnMobile
    val castFlow = playerConnection.service.castConnectionHandler?.isCasting
    val isCasting by castFlow?.collectAsState() ?: remember { mutableStateOf(false) }
    val canUseVideo = !isCasting && playerConnection.shouldBlockPlaybackChanges?.invoke() != true
    var videoMode by remember(song?.id) { mutableStateOf(false) }
    var selectedLive by remember(song?.id) { mutableStateOf<LivePerformanceVideo?>(null) }
    val scope = rememberCoroutineScope()

    // Discover which choices actually work when the song changes. The tabs are only drawn for
    // sources with a resolvable stream; unavailable Video or Live choices never become dead buttons.
    LaunchedEffect(song?.id, onMobile) {
        if (isFullScreen) onToggleFullScreen()
        val requestedSong = song
        video = null
        liveResults = emptyList()
        videoMode = false
        selectedLive = null
        showLivePicker = false
        videoLookupMessage = null
        if (requestedSong == null) {
            findingVideo = false
            liveLoading = false
            return@LaunchedEffect
        }

        findingVideo = true
        liveLoading = true
        val height = if (onMobile) MOBILE_HEIGHT else WIFI_HEIGHT
        kotlinx.coroutines.coroutineScope {
            val videoSearch = async(Dispatchers.IO) {
                runCatching { SongVideos.forSong(requestedSong, height) }.getOrNull()
            }
            val liveSearch = async(Dispatchers.IO) {
                runCatching { SongVideos.liveForSong(requestedSong, height) }.getOrDefault(emptyList())
            }
            video = videoSearch.await()
            liveResults = liveSearch.await()
        }
        findingVideo = false
        liveLoading = false
        if (video == null) {
            Timber.tag("VideoArt").d("No playable official video for ${requestedSong.id}; hiding Video mode")
        }
        if (liveResults.isEmpty()) {
            Timber.tag("VideoArt").d("No playable Live alternatives for ${requestedSong.id}; hiding Live mode")
        }
    }

    val isLiveAlternative = selectedLive != null
    val activeVideoId = selectedLive?.videoId ?: video?.videoId
    val activeStreamUrl = selectedLive?.streamUrl ?: video?.streamUrl

    val modeControls: @Composable () -> Unit = {
        if (!isFullScreen) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    TextButton(
                        onClick = {
                            videoMode = false
                            selectedLive = null
                            showLivePicker = false
                        },
                    ) {
                        Text(
                            "Lagu",
                            color = if (!videoMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (video != null) {
                        TextButton(
                            enabled = !findingVideo && canUseVideo,
                            onClick = {
                                if (!videoAllowed) {
                                    showMobileDataDialog = true
                                } else {
                                    selectedLive = null
                                    showLivePicker = false
                                    videoMode = true
                                }
                            },
                        ) {
                            Text(
                                "Video",
                                color = if (videoMode && !isLiveAlternative) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (liveResults.isNotEmpty()) {
                        TextButton(
                            enabled = canUseVideo,
                            onClick = {
                                if (!videoAllowed) {
                                    showMobileDataDialog = true
                                } else {
                                    showLivePicker = !showLivePicker
                                }
                            },
                        ) {
                            Text(
                                "Live",
                                color = if (isLiveAlternative) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                if (findingVideo || liveLoading) {
                    Text(
                        text = "Memeriksa pilihan video…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                } else if (videoLookupMessage != null && !videoMode) {
                    Text(
                        text = videoLookupMessage.orEmpty(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }

                if (showLivePicker && liveResults.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f))
                            .padding(8.dp),
                    ) {
                        Text(
                            "Pertunjukan langsung",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        liveResults.forEach { candidate ->
                            TextButton(
                                onClick = {
                                    selectedLive = candidate
                                    videoMode = true
                                    showLivePicker = false
                                },
                            ) {
                                Text(
                                    candidate.title,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val artworkOverlay: (@Composable BoxScope.() -> Unit)? =
        if (videoMode && !activeStreamUrl.isNullOrBlank() && activeVideoId != null) {
            ({
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    key(activeVideoId, activeStreamUrl) {
                        AudibleVideo(
                            streamUrl = activeStreamUrl,
                            playerConnection = playerConnection,
                            startAtSongPosition = selectedLive == null,
                            onFailure = {
                                videoMode = false
                                selectedLive = null
                                if (isFullScreen) onToggleFullScreen()
                                videoLookupMessage = "Video gagal diputar. Lagu dilanjutkan."
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .then(if (isFullScreen) Modifier.statusBarsPadding() else Modifier)
                            .padding(8.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.58f))
                            .clickable(onClick = onToggleFullScreen),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.fullscreen),
                            contentDescription = if (isFullScreen) "Keluar dari layar penuh" else "Perbesar video",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            })
        } else {
            null
        }

    if (showMobileDataDialog) {
        MobileDataVideoDialog(onDismiss = { showMobileDataDialog = false })
    }

    if (songContent != null) {
        songContent(VideoStageContent(modeControls, artworkOverlay))
    } else {
        Box(modifier.clipToBounds()) {
            AsyncImage(
                model = song?.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            modeControls()
            artworkOverlay?.invoke(this)
        }
    }
}
/**
 * An opt-in audiovisual player. It temporarily takes playback from the service player;
 * PlayerConnection keeps the queue item unchanged and restores Song mode on disposal or failure.
 */
@OptIn(UnstableApi::class)
@Composable
private fun AudibleVideo(
    streamUrl: String,
    playerConnection: PlayerConnection,
    startAtSongPosition: Boolean,
    onFailure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val inSight = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    var videoSize by remember { mutableStateOf<VideoSize?>(null) }
    var attached by remember { mutableStateOf(false) }

    val player = remember(streamUrl) {
        val http = OkHttpClient.Builder().proxy(YouTube.proxy).build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(http)))
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                volume = 1f
                setMediaItem(MediaItem.fromUri(streamUrl))
            }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) videoSize = size
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    // A short official cut or a completed Live performance must not leave the
                    // service song paused behind a finished frame.
                    playerConnection.detachVideoPlayer(player)
                    onFailure()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Timber.tag("VideoArt").w(error, "A/V playback failed; returning to Song mode")
                playerConnection.detachVideoPlayer(player)
                onFailure()
            }
        }
        player.addListener(listener)
        attached = playerConnection.attachVideoPlayer(player, startAtSongPosition)
        if (attached) player.prepare() else onFailure()
        onDispose {
            player.removeListener(listener)
            playerConnection.detachVideoPlayer(player)
            player.release()
        }
    }

    LaunchedEffect(inSight, player, attached) {
        if (!attached || inSight) return@LaunchedEffect
        // Video playback is foreground-only. Hand playback back to the song when the app
        // leaves the foreground so audio continues normally with the screen off.
        playerConnection.detachVideoPlayer(player)
        onFailure()
    }

    BoxWithConstraints(
        modifier = modifier.clipToBounds().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        // TextureView initially reports no dimensions until its first video frame. Do not
        // stretch that loading frame into the square cover: use a widescreen fit until the real
        // dimensions arrive, then preserve the stream's exact aspect ratio.
        val size = videoSize
        val aspect = size?.let { it.width * it.pixelWidthHeightRatio / it.height } ?: (16f / 9f)
        val containerAspect = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
        val width: Float
        val height: Float
        if (aspect >= containerAspect) {
            width = maxWidth.value
            height = width / aspect
        } else {
            height = maxHeight.value
            width = height * aspect
        }
        val drawModifier = Modifier.requiredSize(width.dp, height.dp)
        AndroidView(
            factory = { TextureView(it).also(player::setVideoTextureView) },
            modifier = drawModifier,
        )
    }
}

/**
 * Legacy muted visual-only renderer. The Song / Video selector above now uses [AudibleVideo]
 * so the selected video's own audio is heard in Video mode.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoArt(
    video: SongVideo,
    playerConnection: PlayerConnection,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val inSight = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    // A video in step draws the song's own moment first, so a paused song shows it too; one on
    // its own may be on a black opening frame until it has started playing.
    var firstFrame by remember { mutableStateOf(false) }
    var hasPlayed by remember { mutableStateOf(false) }
    val onFrame = firstFrame && (video.synced || hasPlayed)
    var videoSize by remember { mutableStateOf<VideoSize?>(null) }
    var surface by remember { mutableStateOf<TextureView?>(null) }
    var bands by remember { mutableFloatStateOf(0f) }
    var bandsLooked by remember { mutableStateOf(false) }
    // A picture that will not play is simply not shown; the artwork is already behind it. A
    // connection that came and went gets another go first — giving up for the rest of the song
    // over one dropped moment is how a video "sometimes does not load".
    var stumbles by remember { mutableIntStateOf(0) }
    val failed = stumbles > VIDEO_TRIES
    // Bands would flash at the top before the picture is brought in past them, so it waits for
    // the first look at them.
    val shown = onFrame && bandsLooked && !failed

    /**
     * How much music is in hand, in milliseconds. Read only where the song's player may be read —
     * on the main thread.
     */
    val songSpare = {
        val song = playerConnection.player
        when {
            song.playbackState == Player.STATE_BUFFERING -> 0L
            // Loaded to its last second, the song needs nothing more from the connection. Counted
            // as short instead, every song's last 45 seconds stopped the picture dead: there is
            // never 45 seconds in hand when fewer than 45 are left.
            song.duration != C.TIME_UNSET && song.bufferedPosition >= song.duration - SONG_END_SLACK_MS -> Long.MAX_VALUE
            else -> song.bufferedPosition - song.currentPosition
        }
    }

    /**
     * The same figure, written down for the picture's load control to read.
     *
     * That control is asked on the player's own thread, and the song's player may only be touched
     * on the main one — asking it there threw on every decision, which the picture then took for
     * a fault of its own. This is kept up to date from the loop below, which runs where it may.
     */
    val songSpareNow = remember { AtomicLong(Long.MAX_VALUE) }

    val player =
        remember {
            val http = OkHttpClient.Builder().proxy(YouTube.proxy).build()
            ExoPlayer
                .Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(http)))
                // The picture holds seconds, not minutes, and fetches nothing at all while the
                // song is short of music. Telling it merely to stop playing was not enough: a
                // paused player keeps filling its buffer, so it went on taking the line the song
                // needed and the song stopped anyway.
                .setLoadControl(PictureBuffer { songSpareNow.get() < SONG_SAFETY_MS })
                .build()
                .apply {
                    volume = 0f
                    // A video that is a different cut of the song — shorter, as a
                    // rule — goes round again when it ends. Seeking it back from
                    // the ended state, as the loop below did, left it standing on
                    // its last frame on some phones; the player's own repeat does
                    // not.
                    if (!video.synced) repeatMode = Player.REPEAT_MODE_ONE
                    setMediaItem(MediaItem.fromUri(checkNotNull(video.streamUrl)))
                }
        }

    // One more go after a stumble, once the song is comfortable again.
    LaunchedEffect(stumbles) {
        if (stumbles in 1..VIDEO_TRIES) {
            delay(VIDEO_RETRY_MS)
            if (songSpare() >= SONG_READY_MS) player.prepare()
        }
    }

    // Nothing is fetched for the picture until the song is comfortable. Starting both at once is
    // what emptied the song's buffer in the first seconds, when it can least afford it.
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(player) {
        while (!started) {
            if (songSpare() >= SONG_READY_MS) {
                player.prepare()
                started = true
            } else {
                delay(1000)
            }
        }
    }

    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    firstFrame = true
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) hasPlayed = true
                }

                override fun onVideoSizeChanged(size: VideoSize) {
                    if (size.width > 0 && size.height > 0) videoSize = size
                }

                override fun onPlayerError(error: PlaybackException) {
                    // Decoration: nobody is told either way, the artwork is already behind it and
                    // the song is untouched.
                    stumbles++
                    Timber.tag("VideoArt").d("video stumbled (${error.errorCodeName}), that is $stumbles")
                }
            }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // Follow the song: play when it plays, and stay on its second. A jump in the video takes a
    // moment to load while the song carries on, so it aims a little ahead, learning from each jump
    // how far; small differences are made up by running the picture slightly faster or slower,
    // which nobody notices without the sound.
    LaunchedEffect(player, inSight) {
        val song = playerConnection.player
        var lead = 800L
        var justJumped = false
        var placed = video.synced
        if (video.synced) player.seekTo(song.currentPosition + lead)
        while (isActive) {
            // The song comes first. While it is still filling — or has little in hand — the
            // picture stops, so the whole of the connection goes to the music. A listener whose
            // song stops has lost the thing they came for; a picture that pauses is nothing.
            val songBuffer = songSpare()
            songSpareNow.set(songBuffer)
            val songIsThin = songBuffer < SONG_SAFETY_MS
            val playing = inSight && song.isPlaying && !songIsThin
            player.playWhenReady = playing
            if (!video.synced) {
                val length = player.duration
                if (!placed && player.playbackState == Player.STATE_READY && length > 0) {
                    val along = if (song.duration > 0) song.currentPosition.toDouble() / song.duration else 0.0
                    player.seekTo(max((along * length).toLong(), OPENING_TITLES_MS.coerceAtMost(length / 4)))
                    placed = true
                } else if (player.playbackState == Player.STATE_ENDED) {
                    // Only if the repeat above somehow let it end.
                    player.seekTo(OPENING_TITLES_MS.coerceAtMost(length / 4))
                    player.playWhenReady = true
                }
            }
            if (video.synced && playing && player.playbackState == Player.STATE_READY) {
                val drift = song.currentPosition - player.currentPosition
                if (justJumped) {
                    // Half the miss, so one slow answer does not throw the next jump far off.
                    lead = (lead + drift / 2).coerceIn(0L, MAX_LEAD_MS)
                    justJumped = false
                }
                when {
                    abs(drift) > JUMP_BEYOND_MS -> {
                        Timber.tag("VideoArt").d("jumping to the song, ${drift}ms off")
                        player.setPlaybackSpeed(1f)
                        player.seekTo(song.currentPosition + lead)
                        justJumped = true
                    }
                    abs(drift) > IN_STEP_MS -> player.setPlaybackSpeed(1f + (drift / 4000f).coerceIn(-0.25f, 0.25f))
                    else -> player.setPlaybackSpeed(1f)
                }
            }
            delay(250)
        }
    }

    // Some videos carry black bands above and below the picture — a cinema-shaped film inside a
    // TV-shaped frame. The picture is brought in close enough to leave them outside. A few frames
    // are looked at, apart, and the thinnest bands seen are kept, so one dark scene is not taken
    // for bands.
    LaunchedEffect(surface, onFrame) {
        val view = surface ?: return@LaunchedEffect
        if (!onFrame) return@LaunchedEffect
        var least = 1f
        for (wait in BAND_LOOKS_MS) {
            delay(wait)
            val frame = view.getBitmap(BAND_SAMPLE_WIDTH, BAND_SAMPLE_HEIGHT) ?: continue
            val pixels = IntArray(frame.width * frame.height)
            frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
            val share = letterboxShare(pixels, frame.width, frame.height)
            frame.recycle()
            if (share != null) {
                least = minOf(least, share)
                bands = if (least >= MIN_BANDS) least else 0f
            }
            bandsLooked = true
        }
        bandsLooked = true
        if (bands > 0f) Timber.tag("VideoArt").d("bands above and below: ${(bands * 100).toInt()}% each")
    }
    val zoom by animateFloatAsState(
        targetValue = 1f / (1f - 2f * bands),
        animationSpec = tween(durationMillis = 600),
        label = "videoArtZoom",
    )

    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 600),
        label = "videoArt",
    )

    BoxWithConstraints(
        modifier = modifier.clipToBounds().alpha(alpha),
        contentAlignment = Alignment.Center,
    ) {
        // Cut to fill, like the artwork: scaled until the picture inside any bands covers both
        // sides, overflow trimmed evenly.
        val size = videoSize
        val drawModifier =
            if (size == null) {
                Modifier.requiredSize(maxWidth, maxHeight)
            } else {
                val aspect = size.width * size.pixelWidthHeightRatio / size.height
                val height = max(maxWidth.value / aspect, maxHeight.value * zoom)
                Modifier.requiredSize((height * aspect).dp, height.dp)
            }
        AndroidView(
            factory = {
                TextureView(it).also { view ->
                    player.setVideoTextureView(view)
                    surface = view
                }
            },
            modifier = drawModifier,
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
