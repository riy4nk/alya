package com.alya.innertube.models

import kotlinx.serialization.Serializable

/**
 * YouTube Music wraps a primary audio track and its optional Song/Video switcher counterpart
 * in this renderer. The counterpart is an explicit server-provided relationship, not a search
 * result inferred from title or artist text.
 */
@Serializable
data class PlaylistPanelVideoWrapperRenderer(
    val primaryRenderer: PrimaryRenderer? = null,
    val counterpart: List<Counterpart>? = null,
) {
    @Serializable
    data class PrimaryRenderer(
        val playlistPanelVideoRenderer: PlaylistPanelVideoRenderer? = null,
    )

    @Serializable
    data class Counterpart(
        val counterpartRenderer: CounterpartRenderer? = null,
    )

    @Serializable
    data class CounterpartRenderer(
        val playlistPanelVideoRenderer: PlaylistPanelVideoRenderer? = null,
    )
}
