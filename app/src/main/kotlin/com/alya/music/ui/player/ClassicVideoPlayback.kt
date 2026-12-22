/**
 * Alya Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */

package com.alya.music.ui.player

import android.view.TextureView
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.alya.innertube.YouTube
import com.alya.innertube.pages.VideoCounterpart
import com.alya.music.models.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
 * Displays the counterpart video on the same ExoPlayer as the audio track. The player therefore
 * owns picture and sound, queue transport, audio focus and seek state; this view only supplies
 * a TextureView surface.
 */
@Composable
fun ClassicCounterpartVideoSurface(
    player: ExoPlayer,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val surface = remember(player) { mutableStateOf<TextureView?>(null) }
    val videoSize =
        remember(player) {
            mutableStateOf(player.videoSize.takeIf { it.width > 0 && it.height > 0 })
        }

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

    BoxWithConstraints(
        modifier = modifier.clipToBounds(),
        contentAlignment = Alignment.Center,
    ) {
        val size = videoSize.value
        val aspectRatio =
            size?.let { it.width * it.pixelWidthHeightRatio / it.height.toFloat() }
                ?.takeIf { it.isFinite() && it > 0f }

        val viewModifier =
            if (aspectRatio == null || maxHeight.value <= 0f) {
                Modifier.fillMaxSize()
            } else {
                val containerAspect = maxWidth.value / maxHeight.value
                val viewWidth = if (aspectRatio >= containerAspect) maxWidth else maxHeight * aspectRatio
                val viewHeight = if (aspectRatio >= containerAspect) maxWidth / aspectRatio else maxHeight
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
            modifier = viewModifier,
        )
    }
}
