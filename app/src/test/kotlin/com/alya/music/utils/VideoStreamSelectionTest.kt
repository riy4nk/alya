package com.alya.music.utils

import com.alya.innertube.models.response.PlayerResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoStreamSelectionTest {
    private fun format(
        itag: Int,
        url: String?,
        mimeType: String,
        height: Int? = null,
        bitrate: Int = 100_000,
        averageBitrate: Int? = bitrate,
        audioQuality: String? = null,
        audioChannels: Int? = null,
        autoDubbed: Boolean? = null,
    ) = PlayerResponse.StreamingData.Format(
        itag = itag,
        url = url,
        mimeType = mimeType,
        bitrate = bitrate,
        width = if (height == null) null else 1280,
        height = height,
        contentLength = null,
        quality = "medium",
        fps = if (height == null) null else 30,
        qualityLabel = null,
        averageBitrate = averageBitrate,
        audioQuality = audioQuality,
        approxDurationMs = null,
        audioSampleRate = if (height == null) 48_000 else null,
        audioChannels = audioChannels,
        loudnessDb = null,
        lastModified = null,
        signatureCipher = null,
        cipher = null,
        audioTrack =
            if (height == null) {
                PlayerResponse.StreamingData.Format.AudioTrack(
                    displayName = null,
                    id = null,
                    isAutoDubbed = autoDubbed,
                )
            } else {
                null
            },
    )

    private fun streaming(
        formats: List<PlayerResponse.StreamingData.Format> = emptyList(),
        adaptive: List<PlayerResponse.StreamingData.Format> = emptyList(),
    ) = PlayerResponse.StreamingData(
        formats = formats,
        adaptiveFormats = adaptive,
        expiresInSeconds = 21_600,
    )

    @Test
    fun prefersMuxedVideoWithItsOwnAudio() {
        val result =
            YTPlayerUtils.selectVideoStreamSources(
                streaming(
                    formats =
                        listOf(
                            format(18, "https://example.test/360.mp4", "video/mp4; codecs=\"avc1, mp4a\"", 360,
                                audioQuality = "AUDIO_QUALITY_MEDIUM", audioChannels = 2),
                            format(22, "https://example.test/720.mp4", "video/mp4; codecs=\"avc1, mp4a\"", 720,
                                audioQuality = "AUDIO_QUALITY_MEDIUM", audioChannels = 2),
                        ),
                    adaptive =
                        listOf(
                            format(137, "https://example.test/video.mp4", "video/mp4; codecs=\"avc1\"", 720),
                            format(140, "https://example.test/audio.mp4", "audio/mp4; codecs=\"mp4a.40.2\"",
                                bitrate = 128_000, audioQuality = "AUDIO_QUALITY_MEDIUM", audioChannels = 2),
                        ),
                ),
                maxHeight = 720,
            )

        assertEquals("https://example.test/720.mp4", result?.videoUrl)
        assertNull(result?.audioUrl)
    }

    @Test
    fun mergesOnlyMatchingAdaptiveVideoAndOriginalAudioTracks() {
        val result =
            YTPlayerUtils.selectVideoStreamSources(
                streaming(
                    adaptive =
                        listOf(
                            format(137, "https://example.test/1080.mp4", "video/mp4; codecs=\"avc1\"", 1080),
                            format(136, "https://example.test/720.mp4", "video/mp4; codecs=\"avc1\"", 720),
                            format(140, "https://example.test/original.m4a", "audio/mp4; codecs=\"mp4a.40.2\"",
                                bitrate = 128_000, audioQuality = "AUDIO_QUALITY_MEDIUM", audioChannels = 2),
                            format(141, "https://example.test/dubbed.m4a", "audio/mp4; codecs=\"mp4a.40.2\"",
                                bitrate = 256_000, audioQuality = "AUDIO_QUALITY_HIGH", audioChannels = 2,
                                autoDubbed = true),
                        ),
                ),
                maxHeight = 720,
                targetHeight = 480,
            )

        assertEquals("https://example.test/720.mp4", result?.videoUrl)
        assertEquals("https://example.test/original.m4a", result?.audioUrl)
    }

    @Test
    fun refusesAdaptiveVideoWithoutItsOwnAudioTrack() {
        val result =
            YTPlayerUtils.selectVideoStreamSources(
                streaming(
                    adaptive =
                        listOf(
                            format(136, "https://example.test/video.mp4", "video/mp4; codecs=\"avc1\"", 720),
                        ),
                ),
                maxHeight = 720,
            )

        assertNull(result)
    }

    @Test
    fun ignoresUnsupportedCodecsAndBlankUrls() {
        val result =
            YTPlayerUtils.selectVideoStreamSources(
                streaming(
                    adaptive =
                        listOf(
                            format(247, "https://example.test/video.webm", "video/webm; codecs=\"vp9\"", 720),
                            format(136, " ", "video/mp4; codecs=\"avc1\"", 720),
                            format(140, "https://example.test/audio.m4a", "audio/mp4; codecs=\"mp4a.40.2\"",
                                bitrate = 128_000, audioQuality = "AUDIO_QUALITY_MEDIUM", audioChannels = 2),
                        ),
                ),
            )

        assertNull(result)
    }
}
