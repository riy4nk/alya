package com.alya.innertube.pages

import com.alya.innertube.models.NavigationEndpoint
import com.alya.innertube.models.PlaylistPanelVideoRenderer
import com.alya.innertube.models.PlaylistPanelVideoWrapperRenderer
import com.alya.innertube.models.Run
import com.alya.innertube.models.Runs
import com.alya.innertube.models.WatchEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoCounterpartTest {
    private fun renderer(
        id: String,
        title: String,
        duration: String,
        musicVideoType: String? = null,
    ) = PlaylistPanelVideoRenderer(
        title = Runs(listOf(Run(title, null))),
        lengthText = Runs(listOf(Run(duration, null))),
        videoId = id,
        navigationEndpoint =
            NavigationEndpoint(
                watchEndpoint =
                    WatchEndpoint(
                        videoId = id,
                        watchEndpointMusicSupportedConfigs =
                            musicVideoType?.let { type ->
                                WatchEndpoint.WatchEndpointMusicSupportedConfigs(
                                    WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig(
                                        musicVideoType = type,
                                    ),
                                )
                            },
                    ),
            ),
    )

    private fun pair() =
        PlaylistPanelVideoWrapperRenderer(
            primaryRenderer =
                PlaylistPanelVideoWrapperRenderer.PrimaryRenderer(
                    playlistPanelVideoRenderer =
                        renderer(
                            id = "audio000001",
                            title = "Original Song",
                            duration = "3:42",
                            musicVideoType = WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.MUSIC_VIDEO_TYPE_ATV,
                        ),
                ),
            counterpart =
                listOf(
                    PlaylistPanelVideoWrapperRenderer.Counterpart(
                        counterpartRenderer =
                            PlaylistPanelVideoWrapperRenderer.CounterpartRenderer(
                                playlistPanelVideoRenderer =
                                    renderer(
                                        id = "video000001",
                                        title = "Original Song Official Video",
                                        duration = "4:05",
                                    ),
                            ),
                    ),
                ),
        )

    @Test
    fun readsYouTubeMusicCounterpartWhenAudioTrackWasRequested() {
        val result = NextPage.videoCounterpart(pair(), "audio000001")

        assertEquals("audio000001", result?.songVideoId)
        assertEquals("video000001", result?.videoVideoId)
        assertEquals("Original Song", result?.songTitle)
        assertEquals("Original Song Official Video", result?.videoTitle)
        assertEquals(222, result?.songDurationSeconds)
        assertEquals(245, result?.videoDurationSeconds)
    }

    @Test
    fun readsSamePairWhenVideoSideWasRequested() {
        val result = NextPage.videoCounterpart(pair(), "video000001")

        assertEquals("audio000001", result?.songVideoId)
        assertEquals("video000001", result?.videoVideoId)
    }

    @Test
    fun rejectsUnrelatedRequestedVideoId() {
        assertNull(NextPage.videoCounterpart(pair(), "unrelated000"))
    }

    @Test
    fun rejectsPairWhosePrimaryIsAlreadyAMusicVideo() {
        val wrapper =
            PlaylistPanelVideoWrapperRenderer(
                primaryRenderer =
                    PlaylistPanelVideoWrapperRenderer.PrimaryRenderer(
                        playlistPanelVideoRenderer =
                            renderer(
                                id = "audio000001",
                                title = "Primary is a video",
                                duration = "3:42",
                                musicVideoType = WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.MUSIC_VIDEO_TYPE_OMV,
                            ),
                    ),
                counterpart = pair().counterpart,
            )

        assertNull(NextPage.videoCounterpart(wrapper, "audio000001"))
    }

    @Test
    fun rejectsUnavailableCounterpart() {
        val original = pair()
        val primaryVideo =
            original.counterpart!!.first().counterpartRenderer!!.playlistPanelVideoRenderer!!
                .copy(unplayableText = Runs(listOf(Run("Unavailable", null))))
        val wrapper =
            original.copy(
                counterpart =
                    listOf(
                        original.counterpart.first().copy(
                            counterpartRenderer =
                                original.counterpart.first().counterpartRenderer!!.copy(
                                    playlistPanelVideoRenderer = primaryVideo,
                                ),
                        ),
                    ),
            )
        assertNull(NextPage.videoCounterpart(wrapper, "audio000001"))
    }

    @Test
    fun onlyTimeMatchedCutsKeepTheSamePlaybackPosition() {
        val counterpart = NextPage.videoCounterpart(pair(), "audio000001")!!
        assertEquals(true, counterpart.copy(songDurationSeconds = 222, videoDurationSeconds = 225).isTimeMatched)
        assertEquals(false, counterpart.copy(songDurationSeconds = 222, videoDurationSeconds = 226).isTimeMatched)
        assertEquals(false, counterpart.copy(videoDurationSeconds = null).isTimeMatched)
        assertEquals(false, counterpart.copy(songDurationSeconds = 0, videoDurationSeconds = 0).isTimeMatched)
    }

    @Test
    fun counterpartIsRequired() {
        val wrapper = pair().copy(counterpart = emptyList())
        assertNull(NextPage.videoCounterpart(wrapper, "audio000001"))
    }
}
