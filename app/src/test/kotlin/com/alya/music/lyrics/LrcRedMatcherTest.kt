/**
 * Alya Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */

package com.alya.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LrcRedMatcherTest {
    @Test
    fun `selects the exact recording duration over a different edit`() {
        val tracks = listOf(
            LrcRedTrack("USABC2400001", "Blue Sky", "Example Artist", duration = 245.0),
            LrcRedTrack("USABC2400002", "Blue Sky", "Example Artist", duration = 218.0),
        )

        val result = LrcRedMatcher.selectBest(
            tracks = tracks,
            title = "Blue Sky",
            artist = "Example Artist",
            album = null,
            durationSeconds = 218,
        )

        assertEquals("USABC2400002", result?.isrc)
    }

    @Test
    fun `rejects a candidate with a different artist`() {
        val tracks = listOf(
            LrcRedTrack("USABC2400001", "Blue Sky", "Another Artist", duration = 218.0),
        )

        val result = LrcRedMatcher.selectBest(
            tracks = tracks,
            title = "Blue Sky",
            artist = "Example Artist",
            album = null,
            durationSeconds = 218,
        )

        assertNull(result)
    }

    @Test
    fun `rejects a different duration edition`() {
        val tracks = listOf(
            LrcRedTrack("USABC2400001", "Blue Sky", "Example Artist", duration = 245.0),
        )

        val result = LrcRedMatcher.selectBest(
            tracks = tracks,
            title = "Blue Sky",
            artist = "Example Artist",
            album = null,
            durationSeconds = 218,
        )

        assertNull(result)
    }
    @Test
    fun `matches artist names with diacritics normalized`() {
        val tracks = listOf(
            LrcRedTrack("USABC2400003", "Halo", "Beyonce", duration = 261.0),
        )

        val result = LrcRedMatcher.selectBest(
            tracks = tracks,
            title = "Halo",
            artist = "Beyoncé",
            album = null,
            durationSeconds = 261,
        )

        assertEquals("USABC2400003", result?.isrc)
    }

}
