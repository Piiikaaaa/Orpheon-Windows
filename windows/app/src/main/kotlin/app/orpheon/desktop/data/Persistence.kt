/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.data

import app.myspoti.catalog.DEFAULT_ORDER
import app.orpheon.desktop.core.LocalPlaylist
import app.orpheon.desktop.core.RepeatMode
import app.orpheon.desktop.core.Song
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where Orpheon keeps its files on this computer: `%APPDATA%\Orpheon`. */
object AppDirs {
    val root: File = File(System.getenv("APPDATA") ?: (System.getProperty("user.home") + File.separator + ".orpheon"), "Orpheon")
        .also { it.mkdirs() }
    val extensions: File = File(root, "extensions").also { it.mkdirs() }
    val logs: File = File(root, "logs").also { it.mkdirs() }
    val covers: File = File(System.getenv("LOCALAPPDATA") ?: root.path, "Orpheon${File.separator}covers").also { it.mkdirs() }
}

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
}

/** One small JSON file, read once and written whole (to a temporary file first, so a crash never half-writes it). */
class JsonFile<T>(private val file: File, private val serializer: KSerializer<T>, private val default: () -> T) {
    @Synchronized
    fun read(): T = runCatching { AppJson.decodeFromString(serializer, file.readText()) }.getOrElse { default() }

    @Synchronized
    fun write(value: T) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(AppJson.encodeToString(serializer, value))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }
}

@Serializable
data class Settings(
    /** Metadata providers asked, in this order (the ones left out are off). */
    val providerOrder: List<String> = DEFAULT_ORDER,
    val countryCode: String = Locale.getDefault().country.ifBlank { "US" },
    val volume: Float = 0.8f,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val eqEnabled: Boolean = false,
    val eqGains: List<Float> = List(10) { 0f },
    /** Folders of music on this computer. */
    val localFolders: List<String> = emptyList(),
    /** Audio-source extensions in the order they are asked; the ones not listed come after, by id. */
    val sourceOrder: List<String> = emptyList(),
    val closeToTray: Boolean = true,
    /** The Immersive look: the cover blurred behind the player, and the lyrics beside it. */
    val immersive: Boolean = true,
    val showLyricsPreview: Boolean = true,
    /** Look for new versions of the app and download them in the background. */
    val autoUpdate: Boolean = true,
    /** Update the installed extensions in the background (never one that asks for more than before). */
    val autoUpdateExtensions: Boolean = true,
)

class SettingsStore(private val file: JsonFile<Settings>) {
    private val _state = MutableStateFlow(file.read())
    val state: StateFlow<Settings> = _state.asStateFlow()

    fun update(change: (Settings) -> Settings) {
        _state.update(change)
        file.write(_state.value)
    }
}

@Serializable
data class LibraryData(
    val liked: List<Song> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val history: List<Song> = emptyList(),
    val recentSearches: List<String> = emptyList(),
)

/** The user's own lists, kept on this computer: liked songs, playlists, what played lately. */
class Library(private val file: JsonFile<LibraryData>) {
    private val _state = MutableStateFlow(file.read())
    val state: StateFlow<LibraryData> = _state.asStateFlow()

    private fun change(f: (LibraryData) -> LibraryData) {
        _state.update(f)
        file.write(_state.value)
    }

    fun isLiked(uri: String): Boolean = _state.value.liked.any { it.uri == uri }

    fun toggleLike(song: Song) = change { d ->
        if (d.liked.any { it.uri == song.uri }) d.copy(liked = d.liked.filterNot { it.uri == song.uri })
        else d.copy(liked = listOf(song) + d.liked)
    }

    fun createPlaylist(name: String, songs: List<Song> = emptyList()): String {
        val id = UUID.randomUUID().toString()
        change { it.copy(playlists = it.playlists + LocalPlaylist(id, name.trim().ifBlank { "New playlist" }, songs)) }
        return id
    }

    fun renamePlaylist(id: String, name: String) = change { d ->
        d.copy(playlists = d.playlists.map { if (it.id == id) it.copy(name = name.trim().ifBlank { it.name }) else it })
    }

    /** The name, description and picture of a playlist (a null [coverFile] keeps the current one; "" removes it). */
    fun editPlaylist(id: String, name: String, description: String, coverFile: String?) = change { d ->
        d.copy(playlists = d.playlists.map {
            if (it.id != id) it else it.copy(
                name = name.trim().ifBlank { it.name }, description = description.trim(),
                coverFile = when (coverFile) { null -> it.coverFile; "" -> null; else -> coverFile },
            )
        })
    }

    fun deletePlaylist(id: String) = change { d -> d.copy(playlists = d.playlists.filterNot { it.id == id }) }

    fun addToPlaylist(id: String, songs: List<Song>) = change { d ->
        d.copy(playlists = d.playlists.map { p ->
            if (p.id != id) p else p.copy(songs = p.songs + songs.filter { s -> p.songs.none { it.uri == s.uri } })
        })
    }

    fun removeFromPlaylist(id: String, uri: String) = change { d ->
        d.copy(playlists = d.playlists.map { p -> if (p.id == id) p.copy(songs = p.songs.filterNot { it.uri == uri }) else p })
    }

    fun moveInPlaylist(id: String, from: Int, to: Int) = change { d ->
        d.copy(playlists = d.playlists.map { p ->
            if (p.id != id || from !in p.songs.indices || to !in p.songs.indices) p
            else p.copy(songs = p.songs.toMutableList().also { it.add(to, it.removeAt(from)) })
        })
    }

    fun played(song: Song) = change { d ->
        d.copy(history = (listOf(song) + d.history.filterNot { it.uri == song.uri }).take(200))
    }

    fun clearHistory() = change { it.copy(history = emptyList()) }

    fun searched(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        change { d -> d.copy(recentSearches = (listOf(q) + d.recentSearches.filterNot { it.equals(q, true) }).take(12)) }
    }

    fun clearSearches() = change { it.copy(recentSearches = emptyList()) }
}
