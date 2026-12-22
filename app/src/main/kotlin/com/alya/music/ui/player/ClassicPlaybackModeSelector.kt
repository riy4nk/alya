/**
 * Alya Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */

package com.alya.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alya.music.R

enum class ClassicPlaybackMode {
    MUSIC,
    VIDEO,
    LIVE,
}

/**
 * YouTube Music-style source selector for the Classic player. Live is available only while a
 * broadcast is active, and Video is available only when an official muxed audio+video stream
 * has actually been resolved.
 */
@Composable
fun ClassicPlaybackModeSelector(
    selectedMode: ClassicPlaybackMode,
    isLive: Boolean,
    canPlayVideo: Boolean,
    onModeSelected: (ClassicPlaybackMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(vertical = 8.dp),
    ) {
        ModeItem(
            mode = ClassicPlaybackMode.MUSIC,
            label = "Music",
            icon = R.drawable.music_note,
            selected = selectedMode == ClassicPlaybackMode.MUSIC,
            enabled = !isLive,
            onClick = { onModeSelected(ClassicPlaybackMode.MUSIC) },
        )
        ModeItem(
            mode = ClassicPlaybackMode.VIDEO,
            label = "Video",
            icon = R.drawable.slow_motion_video,
            selected = selectedMode == ClassicPlaybackMode.VIDEO,
            enabled = !isLive && canPlayVideo,
            onClick = { onModeSelected(ClassicPlaybackMode.VIDEO) },
        )
        ModeItem(
            mode = ClassicPlaybackMode.LIVE,
            label = "Live",
            icon = R.drawable.radio,
            selected = isLive || selectedMode == ClassicPlaybackMode.LIVE,
            enabled = isLive,
            onClick = { onModeSelected(ClassicPlaybackMode.LIVE) },
        )
    }
}

@Composable
private fun ModeItem(
    mode: ClassicPlaybackMode,
    label: String,
    icon: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val foreground =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
            selected -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val background =
        if (selected) MaterialTheme.colorScheme.primaryContainer
        else Color.Transparent

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.width(58.dp),
    ) {
        androidx.compose.foundation.layout.Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(background)
                    .clickable(
                        enabled = enabled,
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = onClick,
                    ),
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = label,
                tint = if (selected && enabled) primary else foreground,
                modifier = Modifier.size(21.dp),
            )
        }
        Text(
            text = label,
            color = foreground,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
