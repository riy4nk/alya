/**
 * Alya Project (C) 2026
 * Licensed under GPL-3.0 | See NOTICE for contributors
 */
package com.alya.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsProviderRegistryTest {
    @Test
    fun `appends providers missing from an existing saved order`() {
        val migrated = LyricsProviderRegistry.deserializeProviderOrder(
            "Paxsenix,LrcLib,BetterLyrics",
        )

        assertEquals("LrcRed", migrated.first())
        assertEquals("Paxsenix", migrated[1])
        assertEquals("BetterLyrics", migrated[2])
        assertTrue("LrcRed", migrated.contains("LrcRed"))
        assertEquals(LyricsProviderRegistry.providerNames.toSet(), migrated.toSet())
    }

    @Test
    fun `does not duplicate providers in a saved order`() {
        val migrated = LyricsProviderRegistry.deserializeProviderOrder(
            "Paxsenix,LrcRed,Paxsenix",
        )

        assertEquals(migrated.size, migrated.distinct().size)
    }
}
