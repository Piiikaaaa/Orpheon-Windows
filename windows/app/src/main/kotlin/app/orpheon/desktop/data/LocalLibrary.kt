/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.data

import app.orpheon.desktop.core.Song
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey

/** The music files of the folders the user chose: found, read for their tags, kept in memory. */
class LocalLibrary {
    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    init {
        // jaudiotagger is very talkative.
        runCatching { Logger.getLogger("org.jaudiotagger").level = Level.OFF }
    }

    companion object {
        val EXTENSIONS = setOf("mp3", "flac", "m4a", "aac", "ogg", "oga", "opus", "wav", "wma", "aiff", "aif", "ape", "wv", "mka")
    }

    suspend fun scan(folders: List<String>) {
        _scanning.value = true
        try {
            val found = withContext(Dispatchers.IO) {
                folders.map(::File).filter { it.isDirectory }
                    .flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension.lowercase() in EXTENSIONS }.toList() }
                    .distinctBy { it.absolutePath }
                    .map(::readSong)
                    .sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }))
            }
            _songs.value = found
        } finally {
            _scanning.value = false
        }
    }

    private fun readSong(file: File): Song {
        var title = file.nameWithoutExtension
        var artist = ""
        var album = ""
        var duration = 0L
        runCatching {
            val audio = AudioFileIO.read(file)
            duration = audio.audioHeader.trackLength * 1000L
            audio.tag?.let { tag ->
                tag.getFirst(FieldKey.TITLE).takeIf { it.isNotBlank() }?.let { title = it }
                artist = tag.getFirst(FieldKey.ARTIST).ifBlank { tag.getFirst(FieldKey.ALBUM_ARTIST) }
                album = tag.getFirst(FieldKey.ALBUM)
            }
        }
        return Song(
            uri = "file:" + file.absolutePath,
            title = title,
            artist = artist.ifBlank { file.parentFile?.parentFile?.name.orEmpty() },
            artists = listOf(artist).filter { it.isNotBlank() },
            album = album.ifBlank { file.parentFile?.name.orEmpty() },
            durationMs = duration,
            // The embedded artwork is read when the cover is shown, not while scanning.
            cover = "localcover:" + file.absolutePath,
            localPath = file.absolutePath,
        )
    }
}
