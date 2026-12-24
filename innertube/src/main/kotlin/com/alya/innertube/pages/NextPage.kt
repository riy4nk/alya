package com.alya.innertube.pages

import com.alya.innertube.models.Album
import com.alya.innertube.models.Artist
import com.alya.innertube.models.BrowseEndpoint
import com.alya.innertube.models.PlaylistPanelVideoRenderer
import com.alya.innertube.models.PlaylistPanelVideoWrapperRenderer
import com.alya.innertube.models.SongItem
import com.alya.innertube.models.WatchEndpoint
import com.alya.innertube.models.oddElements
import com.alya.innertube.models.splitBySeparator
import com.alya.innertube.utils.parseTime

/**
 * An explicit audio-track/video pair supplied by YouTube Music's watch playlist response.
 * The player preserves the timestamp only when both cuts have effectively the same duration.
 * When they differ, there is no alignment map in this response, so Video starts at 00:00.
 */
data class VideoCounterpart(
    val songVideoId: String,
    val songTitle: String,
    val songDurationSeconds: Int?,
    val videoVideoId: String,
    val videoTitle: String,
    val videoDurationSeconds: Int?,
) {
    /** True only when both streams are within three seconds of the same cut. */
    val isTimeMatched: Boolean
        get() =
            songDurationSeconds?.let { songLength ->
                videoDurationSeconds?.let { videoLength ->
                    songLength > 0 &&
                        videoLength > 0 &&
                        kotlin.math.abs(songLength - videoLength) <= 3
                }
            } == true
}

data class NextResult(
    val title: String? = null,
    val items: List<SongItem>,
    val currentIndex: Int? = null,
    val lyricsEndpoint: BrowseEndpoint? = null,
    val relatedEndpoint: BrowseEndpoint? = null,
    val continuation: String?,
    val endpoint: WatchEndpoint, // current or continuation next endpoint
)

object NextPage {
    /**
     * Extract the pair only from YouTube Music's wrapper renderer. The requested id may be
     * either side: the watch playlist returns the audio track as primary and the official video
     * as its counterpart, even when the caller opened the video side.
     */
    fun videoCounterpart(
        wrapper: PlaylistPanelVideoWrapperRenderer,
        requestedVideoId: String,
    ): VideoCounterpart? {
        val song = wrapper.primaryRenderer?.playlistPanelVideoRenderer ?: return null
        val video =
            wrapper.counterpart
                ?.firstOrNull()
                ?.counterpartRenderer
                ?.playlistPanelVideoRenderer
                ?: return null
        if (song.unplayableText != null || video.unplayableText != null) return null

        val songId = song.videoId ?: song.navigationEndpoint.watchEndpoint?.videoId ?: return null
        val videoId = video.videoId ?: video.navigationEndpoint.watchEndpoint?.videoId ?: return null
        if (songId == videoId || requestedVideoId != songId && requestedVideoId != videoId) return null

        val songType = song.navigationEndpoint.musicVideoType
        if (songType != null && songType != WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.MUSIC_VIDEO_TYPE_ATV) {
            return null
        }

        return VideoCounterpart(
            songVideoId = songId,
            songTitle = song.title?.runs?.firstOrNull()?.text.orEmpty(),
            songDurationSeconds = song.lengthText?.runs?.firstOrNull()?.text?.parseTime(),
            videoVideoId = videoId,
            videoTitle = video.title?.runs?.firstOrNull()?.text.orEmpty(),
            videoDurationSeconds = video.lengthText?.runs?.firstOrNull()?.text?.parseTime(),
        )
    }

    fun fromPlaylistPanelVideoRenderer(renderer: PlaylistPanelVideoRenderer): SongItem? {
        val longByLineRuns = renderer.longBylineText?.runs?.splitBySeparator() ?: return null

        // Extract library tokens using the new method that properly handles multiple toggle items
        val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)

        return SongItem(
            id = renderer.videoId
                ?: renderer.navigationEndpoint.watchEndpoint?.videoId
                ?: return null,
            title =
                renderer.title
                    ?.runs
                    ?.firstOrNull()
                    ?.text ?: return null,
            artists =
                longByLineRuns.firstOrNull()?.oddElements()?.map {
                    Artist(
                        name = it.text,
                        id = it.navigationEndpoint?.browseEndpoint?.browseId,
                    )
                } ?: return null,
            album =
                longByLineRuns
                    .getOrNull(1)
                    ?.firstOrNull()
                    ?.takeIf {
                        it.navigationEndpoint?.browseEndpoint != null
                    }?.let {
                        Album(
                            name = it.text,
                            id = it.navigationEndpoint?.browseEndpoint?.browseId!!,
                        )
                    },
            duration =
                renderer.lengthText
                    ?.runs
                    ?.firstOrNull()
                    ?.text
                    ?.parseTime() ?: return null,
            musicVideoType = renderer.navigationEndpoint.musicVideoType,
            thumbnail =
                renderer.thumbnail.thumbnails
                    .lastOrNull()
                    ?.url ?: return null,
            explicit =
                renderer.badges?.find {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } != null,
            libraryAddToken = libraryTokens.addToken,
            libraryRemoveToken = libraryTokens.removeToken
        )
    }
}
