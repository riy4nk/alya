/**
 * Alya Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */

package com.alya.music.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.alya.music.R

/**
 * Icon-only source switch, positioned immediately under "Now Playing" in Classic.
 * The selector is only composed when YouTube Music supplied an explicit counterpart.
 */
@Composable
fun ClassicPlaybackModeSelector(
    isVideoMode: Boolean,
    isLoading: Boolean,
    enabled: Boolean,
    onMusic: () -> Unit,
    onVideo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeTint = MaterialTheme.colorScheme.primary
    val inactiveTint = MaterialTheme.colorScheme.onSurfaceVariant
    val buttonEnabled = enabled && !isLoading

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onMusic,
            enabled = buttonEnabled,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = "Music" },
        ) {
            Icon(
                painter = painterResource(R.drawable.music_note),
                contentDescription = null,
                tint = if (isVideoMode) inactiveTint else activeTint,
                modifier = Modifier.size(24.dp),
            )
        }

        IconButton(
            onClick = onVideo,
            enabled = buttonEnabled,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = "Video" },
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.videocam),
                    contentDescription = null,
                    tint = if (isVideoMode) activeTint else inactiveTint,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}
