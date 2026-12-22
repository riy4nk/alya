/**
 * Alya Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 *
 * Selectable player LAYOUTS (not colours). The player's colours stay dynamic
 * (album-art driven); only the arrangement of art / controls changes.
 */

package com.alya.music.ui.player

import androidx.annotation.StringRes
import com.alya.music.R

enum class PlayerDesign(
    val id: String,          // stable, persisted — never rename
    @StringRes val nameRes: Int,
) {
    CLASSIC("classic", R.string.player_design_classic),
    RING("ring", R.string.player_design_ring),
    FULL_ART("full_art", R.string.player_design_full_art),
    RECORD("record", R.string.player_design_record),
    CASSETTE("cassette", R.string.player_design_cassette),
    RADIO("radio", R.string.player_design_radio),
    ;

    /** Full Art puts the artwork behind everything, with the controls over it. */
    val fillsScreen: Boolean get() = this == FULL_ART

    companion object {
        fun fromId(id: String?): PlayerDesign =
            when (id) {
                // Older installs may still have the removed Video layout saved. Keep them
                // compatible by opening the Classic layout, where Song / Video lives now.
                "video" -> CLASSIC
                else -> entries.firstOrNull { it.id == id } ?: CLASSIC
            }
    }
}
