/**
 * Alya Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */

package com.alya.music.ui.player

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.alya.innertube.YouTube
import com.alya.innertube.pages.VideoCounterpart
import com.alya.music.models.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Quality ceiling for the original video stream used by Classic's video-cover mode. */
enum class ClassicVideoQuality(
    val label: String,
    val targetHeight: Int?,
) {
    AUTO("Auto", null),
    P360("360p", 360),
    P480("480p", 480),
    P720("720p", 720),
}

/** Fit keeps the whole frame visible; Fill covers the artwork slot and may crop its edges. */
enum class ClassicVideoScaling(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
}

/**
 * Resolve only YouTube Music's explicit Song/Video pair. Text search is intentionally not used:
 * a title match or a verified channel is not proof that two uploads are counterparts.
 */
@Composable
fun rememberClassicVideoCounterpart(song: MediaMetadata?): VideoCounterpart? {
    val counterpart by produceState<VideoCounterpart?>(
        initialValue = null,
        key1 = song?.id,
        key2 = song?.isEpisode,
        key3 = song?.isVideoSong,
    ) {
        value = null
        val currentSong = song ?: return@produceState
        if (currentSong.isEpisode || currentSong.isVideoSong || currentSong.id.isBlank()) {
            return@produceState
        }

        value =
            withContext(Dispatchers.IO) {
                YouTube.videoCounterpart(currentSong.id).getOrNull()
            }?.takeIf { it.songVideoId == currentSong.id }
    }
    return counterpart
}

/**
 * Shows the counterpart video inside Classic's artwork slot.
 *
 * The ExoPlayer is playing the counterpart's own muxed audio/video URL; this composable only
 * supplies its TextureView surface and never creates a second audio player.
 */
@OptIn(UnstableApi::class)
@Composable
fun ClassicCounterpartVideoSurface(
    player: ExoPlayer,
    resetKey: String,
    quality: ClassicVideoQuality,
    onQualityChange: (ClassicVideoQuality) -> Unit,
    scaling: ClassicVideoScaling,
    onScalingChange: (ClassicVideoScaling) -> Unit,
    onSwipeNext: (() -> Unit)? = null,
    onSwipePrevious: (() -> Unit)? = null,
    compactControls: Boolean = false,
    modifier: Modifier = Modifier,
    containerHeight: Int = 720,
) {
    val surface = remember(player) { mutableStateOf<TextureView?>(null) }
    val videoSize =
        remember(player) {
            mutableStateOf(player.videoSize.takeIf { it.width > 0 && it.height > 0 })
        }
    var zoom by remember(player) { mutableFloatStateOf(1f) }
    var panX by remember(player) { mutableFloatStateOf(0f) }
    var panY by remember(player) { mutableFloatStateOf(0f) }
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    var scalingMenuExpanded by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onVideoSizeChanged(newSize: VideoSize) {
                    videoSize.value = newSize.takeIf { it.width > 0 && it.height > 0 }
                }
            }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            surface.value?.let(player::clearVideoTextureView)
            surface.value = null
        }
    }

    LaunchedEffect(scaling, player, resetKey) {
        // A new base aspect mode changes the crop boundary; start from a predictable frame.
        zoom = 1f
        panX = 0f
        panY = 0f
    }

    BoxWithConstraints(
        modifier = modifier.clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val containerWidthPx = constraints.maxWidth.toFloat()
        val containerHeightPx = constraints.maxHeight.toFloat()
        val size = videoSize.value
        val aspectRatio =
            size?.let { it.width * it.pixelWidthHeightRatio / it.height.toFloat() }
                ?.takeIf { it.isFinite() && it > 0f }
        val containerWidthDp = with(density) { constraints.maxWidth.toDp() }
        val containerHeightDp = with(density) { constraints.maxHeight.toDp() }
        val containerAspect =
            if (constraints.maxHeight > 0) {
                constraints.maxWidth.toFloat() / constraints.maxHeight.toFloat()
            } else {
                1f
            }

        val viewWidth =
            when {
                aspectRatio == null -> containerWidthDp
                scaling == ClassicVideoScaling.FIT && aspectRatio >= containerAspect -> containerWidthDp
                scaling == ClassicVideoScaling.FIT -> containerHeightDp * aspectRatio
                aspectRatio >= containerAspect -> containerHeightDp * aspectRatio
                else -> containerWidthDp
            }
        val viewHeight =
            when {
                aspectRatio == null -> containerHeightDp
                scaling == ClassicVideoScaling.FIT && aspectRatio >= containerAspect -> containerWidthDp / aspectRatio
                scaling == ClassicVideoScaling.FIT -> containerHeightDp
                aspectRatio >= containerAspect -> containerHeightDp
                else -> containerWidthDp / aspectRatio
            }
        val baseWidthPx = with(density) { viewWidth.toPx() }
        val baseHeightPx = with(density) { viewHeight.toPx() }

        val viewModifier =
            if (aspectRatio == null || constraints.maxHeight <= 0) {
                Modifier.fillMaxSize()
            } else {
                Modifier.requiredSize(viewWidth, viewHeight)
            }

        AndroidView(
            factory = { viewContext ->
                TextureView(viewContext).also { textureView ->
                    surface.value = textureView
                    player.setVideoTextureView(textureView)
                }
            },
            update = { textureView ->
                if (surface.value !== textureView) {
                    surface.value?.let(player::clearVideoTextureView)
                    surface.value = textureView
                    player.setVideoTextureView(textureView)
                }
            },
            modifier =
                viewModifier
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = panX
                        translationY = panY
                    },
        )

        // Transparent Compose layer receives multi-touch above the native TextureView.
        // Keep quality/scaling controls on the video itself so they remain discoverable.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(player, scaling, resetKey, baseWidthPx, baseHeightPx, onSwipeNext, onSwipePrevious) {
                    val swipeThreshold = with(density) { 72.dp.toPx() }
                    while (true) {
                        var horizontalSwipe = 0f
                        var swipeTriggered = false
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            val nextZoom = (zoom * gestureZoom).coerceIn(0.35f, 4f)
                            val isSingleScaleHorizontalSwipe =
                                zoom <= 1.01f &&
                                    gestureZoom in 0.995f..1.005f &&
                                    kotlin.math.abs(pan.x) > kotlin.math.abs(pan.y)
                            if (isSingleScaleHorizontalSwipe) {
                                horizontalSwipe += pan.x
                                if (!swipeTriggered && kotlin.math.abs(horizontalSwipe) >= swipeThreshold) {
                                    swipeTriggered = true
                                    if (horizontalSwipe < 0f) onSwipeNext?.invoke() else onSwipePrevious?.invoke()
                                }
                            } else if (gestureZoom !in 0.995f..1.005f || zoom > 1.01f) {
                                val maxPanX = ((baseWidthPx * nextZoom - containerWidthPx) / 2f).coerceAtLeast(0f)
                                val maxPanY = ((baseHeightPx * nextZoom - containerHeightPx) / 2f).coerceAtLeast(0f)
                                zoom = nextZoom
                                panX = (panX + pan.x).coerceIn(-maxPanX, maxPanX)
                                panY = (panY + pan.y).coerceIn(-maxPanY, maxPanY)
                            }
                        }
                    }
                },
        ) {
            ClassicVideoSettingsControls(
                quality = quality,
                onQualityChange = onQualityChange,
                scaling = scaling,
                onScalingChange = onScalingChange,
                containerHeight = 720,
                compact = compactControls,
                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
            )
        }
    }
}

/** Visible controls are placed in the player header, outside the TextureView surface. */
@Composable
fun ClassicVideoSettingsControls(
    quality: ClassicVideoQuality,
    onQualityChange: (ClassicVideoQuality) -> Unit,
    scaling: ClassicVideoScaling,
    onScalingChange: (ClassicVideoScaling) -> Unit,
    containerHeight: Int = 720,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    var scalingMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(16.dp))
            .padding(horizontal = 4.dp, vertical = if (compact) 3.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TextButton(
                onClick = { qualityMenuExpanded = true },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = if (compact) 9.dp else 12.dp,
                    vertical = if (compact) 2.dp else 6.dp,
                ),
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            ) {
                Text(
                    quality.label,
                    style = if (compact) androidx.compose.material3.MaterialTheme.typography.labelMedium
                    else androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
            }
            DropdownMenu(
                expanded = qualityMenuExpanded,
                onDismissRequest = { qualityMenuExpanded = false },
            ) {
                ClassicVideoQuality.values().filter { it.targetHeight == null || it.targetHeight <= containerHeight }.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            qualityMenuExpanded = false
                            if (option != quality) onQualityChange(option)
                        },
                    )
                }
            }
        }
        Box {
            TextButton(
                onClick = { scalingMenuExpanded = true },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = if (compact) 9.dp else 12.dp,
                    vertical = if (compact) 2.dp else 6.dp,
                ),
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            ) {
                Text(
                    scaling.label,
                    style = if (compact) androidx.compose.material3.MaterialTheme.typography.labelMedium
                    else androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
            }
            DropdownMenu(
                expanded = scalingMenuExpanded,
                onDismissRequest = { scalingMenuExpanded = false },
            ) {
                ClassicVideoScaling.values().forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            scalingMenuExpanded = false
                            if (option != scaling) onScalingChange(option)
                        },
                    )
                }
            }
        }
    }
}

