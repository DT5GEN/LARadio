package app.smradio.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.smradio.data.Station
import app.smradio.playback.rec.Recording

const val ROOT_ID = LibraryTree.ROOT

/**
 * title and artist both hold the station name. When the stream sends ICY metadata,
 * ExoPlayer replaces the title with the current track, so "title != artist" means
 * "now playing info is available".
 */
/** [artwork]: the retro cover ([RetroArtwork]) for items that play; browse lists go without it. */
fun Station.toMediaItem(streamUrl: String?, artwork: android.net.Uri? = null): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(name)
        .setArtist(name)
        .setAlbumTitle(listOfNotNull(frequency, description).joinToString(" · "))
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
        .setExtras(Bundle().apply { putString("stationId", id) })
        .apply { if (artwork != null) setArtworkUri(artwork) }
        .build()
    val builder = MediaItem.Builder().setMediaId(id).setMediaMetadata(metadata)
    if (streamUrl != null) builder.setUri(streamUrl)
    return builder.build()
}

/** A saved recording as a session item: id "rec:<id>", the file itself as the uri. */
fun Recording.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(MediaIds.recording(id))
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist ?: stationName)
            .setAlbumTitle(stationName)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
    )
    .build()

private fun folder(id: String, title: String, type: Int): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(type)
            .build()
    )
    .build()

/** A node of [LibraryTree] as a Media3 item; [favorites] and [recordings] are the folder titles. */
fun LibraryTree.Node.toMediaItem(favorites: String, recordings: String): MediaItem = when (kind) {
    LibraryTree.Kind.STATION -> requireNotNull(station) { "a station node without a station: $id" }.toMediaItem(null)
    LibraryTree.Kind.GENRE -> folder(id, title, MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS)
    LibraryTree.Kind.FAVORITES -> folder(id, favorites, MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS)
    LibraryTree.Kind.RECORDINGS -> folder(id, recordings, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
    LibraryTree.Kind.RECORDING -> MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(subtitle)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
        )
        .build()
}

fun rootItem(): MediaItem = MediaItem.Builder()
    .setMediaId(ROOT_ID)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle("Santa Monica Radio")
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            .build()
    )
    .build()
