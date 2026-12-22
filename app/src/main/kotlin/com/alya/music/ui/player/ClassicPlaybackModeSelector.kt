/**
 * Alya Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */

package com.alya.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.alya.music.R

enum class ClassicPlaybackMode {
    MUSIC,
    VIDEO,
    LIVE,
}

/**
 * Compact, icon-only source switch placed directly under the Now Playing header.
 * Each item owns a 48dp touch target; labels are provided to accessibility services.
 */
@Composable
fun ClassicPlaybackModeSelector(
    selectedMode: ClassicPlaybackMode,
    isLive: Boolean,
    onModeSelected: (ClassicPlaybackMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        ModeIcon(
            description = "Music",
            icon = R.drawable.music_note,
            selected = selectedMode == ClassicPlaybackMode.MUSIC,
            enabled = !isLive,
            onClick = { onModeSelected(ClassicPlaybackMode.MUSIC) },
        )
        ModeIcon(
            description = "Video",
            icon = R.drawable.videocam,
            selected = selectedMode == ClassicPlaybackMode.VIDEO,
            enabled = !isLive,
            onClick = { onModeSelected(ClassicPlaybackMode.VIDEO) },
        )
        ModeIcon(
            description = "Live",
            icon = R.drawable.radio,
            selected = isLive || selectedMode == ClassicPlaybackMode.LIVE,
            enabled = isLive,
            onClick = { onModeSelected(ClassicPlaybackMode.LIVE) },
        )
    }
}

@Composable
private fun ModeIcon(
    description: String,
    icon: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tint =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
            selected -> primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val background =
        if (selected && enabled) MaterialTheme.colorScheme.primaryContainer
        else Color.Transparent

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(background)
                .semantics { contentDescription = description }
                .clickable(
                    enabled = enabled,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onClick,
                ),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}
