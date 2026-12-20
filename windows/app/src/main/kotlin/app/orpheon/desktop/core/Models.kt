/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.core

import app.myspoti.api.Album
import app.myspoti.api.Artist
import app.myspoti.api.Track
import app.myspoti.api.best
import app.myspoti.extensions.TrackInfo
import kotlinx.serialization.Serializable

/**
 * A song as the desktop app keeps it: from a public catalogue (`deezer:track:…`) or from a file on the computer
 * ([localPath]). Plain data, so queues, playlists and the history are saved as they are.
 */
@Serializable
data class Song(
    val uri: String,
    val title: String,
    val artist: String,
    val artists: List<String> = emptyList(),
    val artistUri: String? = null,
    val album: String = "",
    val albumUri: String? = null,
    val cover: String? = null,
    val durationMs: Long = 0,
    val isrc: String? = null,
    val localPath: String? = null,
    val explicit: Boolean = false,
) {
    val isLocal: Boolean get() = localPath != null

    /** What the extensions' hooks receive. */
    fun toTrackInfo(): TrackInfo = TrackInfo(
        id = uri.substringAfterLast(':'),
        uri = uri,
        title = title,
        artist = artist,
        artists = artists.ifEmpty { listOf(artist) }.filter { it.isNotBlank() },
        album = album,
        durationMs = durationMs,
        isrc = isrc,
        cover = cover,
    )

    /** "Artist · Album" for a second line. */
    val subtitle: String get() = listOf(artist, album).filter { it.isNotBlank() }.joinToString(" · ")
}

fun Track.toSong(isrc: String? = null): Song = Song(
    uri = uri,
    title = name,
    artist = artists.firstOrNull()?.name.orEmpty(),
    artists = artists.map { it.name },
    artistUri = artists.firstOrNull()?.uri?.takeIf { it.isNotEmpty() },
    album = album?.name.orEmpty(),
    albumUri = album?.uri?.takeIf { it.isNotEmpty() },
    cover = album?.images?.best(300)?.url,
    durationMs = durationMs,
    isrc = isrc,
    explicit = explicit,
)

/** A card of an album or an artist in a grid. */
data class Card(val uri: String, val title: String, val subtitle: String, val cover: String?, val round: Boolean = false)

fun Album.toCard() = Card(uri, name, artists.joinToString(", ") { it.name } + (releaseDate?.take(4)?.let { " · $it" } ?: ""), images.best(300)?.url)

fun Artist.toCard() = Card(uri, name, "Artist", images.best(300)?.url, round = true)

@Serializable
data class LocalPlaylist(
    val id: String,
    val name: String,
    val songs: List<Song> = emptyList(),
    val description: String = "",
    /** A picture the user chose (a file on this computer, as `localcover:` would not do: see [ImageLoader]); null: the first song's cover. */
    val coverFile: String? = null,
)

/** One line of lyrics; [timeMs] is 0 for every line of unsynced text. */
data class LyricLine(val timeMs: Long, val text: String, val translation: String? = null)

data class Lyrics(val lines: List<LyricLine>, val synced: Boolean, val provider: String)

enum class RepeatMode { OFF, ALL, ONE }
