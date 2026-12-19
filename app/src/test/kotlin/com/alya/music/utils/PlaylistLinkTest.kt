package com.alya.music.utils

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaylistLinkTest {
    private val ids = listOf("JGwWNGJdvx8", "NJAv_7lHUIU", "tvTRZJ-4EyI")

    @Test
    fun `a shared playlist comes back as it went in`() {
        val link = PlaylistLink.build("Raja's road trip 🎵", ids)
        val shared = PlaylistLink.parse(Uri.parse(link))
        assertEquals("Raja's road trip 🎵", shared?.name)
        assertEquals(ids, shared?.songIds)
    }

    @Test
    fun `the songs are not in the part a browser sends to the site`() {
        val link = PlaylistLink.build("Trip", ids)
        assertEquals(ids.joinToString(""), link.substringAfter('#').substringAfterLast('.'))
        assertEquals(false, link.substringBefore('#').contains(ids.first()))
    }

    @Test
    fun `the app's own link opens too`() {
        val link = PlaylistLink.build("Trip", ids)
        val appLink = "alya://playlist#" + link.substringAfter('#')
        assertEquals(ids, PlaylistLink.parse(Uri.parse(appLink))?.songIds)
    }

    @Test
    fun `a very long playlist is cut to what a link can hold`() {
        val many = List(400) { "JGwWNGJdvx8" }
        assertEquals(PlaylistLink.MAX_SONGS, PlaylistLink.parse(Uri.parse(PlaylistLink.build("Long", many)))?.songIds?.size)
    }

    @Test
    fun `links that are not ours are left alone`() {
        listOf(
            "https://music.youtube.com/playlist?list=RDCLAK5uy",
            "https://riy4nk.github.io/alya/listen#abc",
            "https://riy4nk.github.io/alya/playlist",
            "https://riy4nk.github.io/alya/playlist#2.abc.def",
        ).forEach { assertNull(it, PlaylistLink.parse(Uri.parse(it))) }
    }
}
