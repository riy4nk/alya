package com.alya.innertube.pages

import com.alya.innertube.models.Album
import com.alya.innertube.models.AlbumItem
import com.alya.innertube.models.Artist
import com.alya.innertube.models.ArtistItem
import com.alya.innertube.models.MusicResponsiveListItemRenderer
import com.alya.innertube.models.MusicTwoRowItemRenderer
import com.alya.innertube.models.PlaylistItem
import com.alya.innertube.models.SongItem
import com.alya.innertube.models.YTItem
import com.alya.innertube.models.oddElements
import com.alya.innertube.utils.parseTime

data class LibraryAlbumsPage(
    val albums: List<AlbumItem>,
    val continuation: String?,
) {
    companion object {
        fun fromMusicTwoRowItemRenderer(renderer: MusicTwoRowItemRenderer): AlbumItem? {
            return AlbumItem(
                        browseId = renderer.navigationEndpoint.browseEndpoint?.browseId ?: return null,
                        playlistId = renderer.thumbnailOverlay?.musicItemThumbnailOverlayRenderer?.content
                            ?.musicPlayButtonRenderer?.playNavigationEndpoint
                            ?.watchPlaylistEndpoint?.playlistId ?: return null,
                        title = renderer.title.runs?.firstOrNull()?.text ?: return null,
                        artists = null,
                        year = renderer.subtitle?.runs?.lastOrNull()?.text?.toIntOrNull(),
                        thumbnail = renderer.thumbnailRenderer.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
                        explicit = renderer.subtitleBadges?.find {
                            it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                        } != null
                    )
        }
    }
}
