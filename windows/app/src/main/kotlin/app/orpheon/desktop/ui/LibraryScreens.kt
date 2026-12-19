/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.orpheon.desktop.AppState
import app.orpheon.desktop.Route
import app.orpheon.desktop.core.Card
import app.orpheon.desktop.core.Song
import java.io.File
import javax.swing.JFileChooser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Asks for a folder with Windows' own dialog (Swing's, which runs on the UI thread). */
suspend fun chooseFolder(title: String): File? = withContext(Dispatchers.IO) {
    var chosen: File? = null
    javax.swing.SwingUtilities.invokeAndWait {
        val chooser = JFileChooser().apply {
            dialogTitle = title
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chosen = chooser.selectedFile
    }
    chosen
}

/** Asks for a file (a .zip extension package, say). */
suspend fun chooseFile(title: String, extension: String): File? = withContext(Dispatchers.IO) {
    var chosen: File? = null
    javax.swing.SwingUtilities.invokeAndWait {
        val chooser = JFileChooser().apply {
            dialogTitle = title
            fileFilter = javax.swing.filechooser.FileNameExtensionFilter(".$extension", extension)
        }
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chosen = chooser.selectedFile
    }
    chosen
}

@Composable
fun LibraryScreen(app: AppState) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Liked songs", "Playlists", "On this computer", "History")
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        Spacer(Modifier.height(24.dp))
        Title("Your library")
        TabRow(tab, Modifier.padding(top = 12.dp), containerColor = Palette.Background) {
            tabs.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        when (tab) {
            0 -> LikedTab(app)
            1 -> PlaylistsTab(app)
            2 -> LocalTab(app)
            else -> HistoryTab(app)
        }
    }
}

@Composable
private fun SongList(app: AppState, songs: List<Song>, empty: String, extraMenu: @Composable (Song, () -> Unit) -> Unit = { _, _ -> }) {
    val playing = app.player.ui.collectAsState().value.song?.uri
    if (songs.isEmpty()) { Empty(empty); return }
    LazyColumn(Modifier.fillMaxSize()) {
        item { PlayButtons(app, songs, Modifier.padding(vertical = 14.dp)) }
        itemsIndexed(songs, key = { i, s -> "$i${s.uri}" }) { i, s ->
            SongRow(app, s, index = i, playing = playing == s.uri, onPlay = { app.player.play(songs, i) }, extraMenu = { close -> extraMenu(s, close) })
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun LikedTab(app: AppState) {
    val data by app.library.state.collectAsState()
    SongList(app, data.liked, "Tap the ♡ of a song and it will be here.")
}

@Composable
private fun HistoryTab(app: AppState) {
    val data by app.library.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        if (data.history.isNotEmpty()) TextButton(onClick = { app.library.clearHistory() }, modifier = Modifier.padding(top = 8.dp)) { Text("Clear history") }
        SongList(app, data.history, "Nothing played yet.")
    }
}

@Composable
private fun PlaylistsTab(app: AppState) {
    val data by app.library.state.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Button(onClick = { creating = true }, modifier = Modifier.padding(vertical = 14.dp)) { Text("＋  New playlist") }
        if (data.playlists.isEmpty()) Empty("No playlists yet.")
        else CardGridPlaylists(app, data.playlists.map { Card(it.id, it.name, "${it.songs.size} songs", it.songs.firstOrNull()?.cover) })
    }
    if (creating) AlertDialog(
        onDismissRequest = { creating = false },
        title = { Text("New playlist") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { app.library.createPlaylist(name); name = ""; creating = false }) { Text("Create") } },
        dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } },
    )
}

@Composable
private fun CardGridPlaylists(app: AppState, cards: List<Card>) = AlbumGrid(app, cards) { app.go(Route.Playlist(it.uri)) }

@Composable
private fun LocalTab(app: AppState) {
    val settings by app.settings.state.collectAsState()
    val songs by app.local.songs.collectAsState()
    val scanning by app.local.scanning.collectAsState()
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                scope.launch {
                    val folder = chooseFolder("Choose a folder of music") ?: return@launch
                    app.settings.update { s -> s.copy(localFolders = (s.localFolders + folder.absolutePath).distinct()) }
                    app.local.scan(app.settings.state.value.localFolders)
                }
            }) { Text("＋  Add a folder") }
            OutlinedButton(onClick = { scope.launch { app.local.scan(settings.localFolders) } }, enabled = !scanning) { Text(if (scanning) "Reading…" else "Scan again") }
            Dim("${songs.size} songs")
        }
        settings.localFolders.forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dim(f, Modifier.weight(1f))
                TextButton(onClick = {
                    app.settings.update { s -> s.copy(localFolders = s.localFolders - f) }
                    scope.launch { app.local.scan(app.settings.state.value.localFolders) }
                }) { Text("Remove") }
            }
        }
        Spacer(Modifier.height(6.dp))
        SongList(app, songs, if (settings.localFolders.isEmpty()) "Add a folder: its songs play without any extension." else "No music files found in these folders.")
    }
}

@Composable
fun PlaylistScreen(app: AppState, id: String) {
    val data by app.library.state.collectAsState()
    val playlist = data.playlists.firstOrNull { it.id == id }
    var renaming by remember { mutableStateOf(false) }
    var name by remember(playlist?.name) { mutableStateOf(playlist?.name.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        BackBar(app)
        if (playlist == null) { Empty("This playlist does not exist any more."); return@Column }
        Row(verticalAlignment = Alignment.Bottom) {
            Cover(app, playlist.songs.firstOrNull()?.cover, 160.dp)
            Spacer(Modifier.width(20.dp))
            Column {
                Dim("PLAYLIST")
                Title(playlist.name)
                Dim("${playlist.songs.size} songs")
                Row(Modifier.padding(top = 6.dp)) {
                    TextButton(onClick = { renaming = true }) { Text("Rename") }
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
                }
            }
        }
        SongList(app, playlist.songs, "Empty: use “Add to a playlist…” in the ⋯ menu of any song.") { s, close ->
            DropdownMenuItem(text = { Text("Remove from this playlist") }, onClick = { app.library.removeFromPlaylist(id, s.uri); close() })
        }
    }
    if (renaming) AlertDialog(
        onDismissRequest = { renaming = false },
        title = { Text("Rename") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { app.library.renamePlaylist(id, name); renaming = false }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
    )
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this playlist?") },
        text = { Text("The songs stay where they are; only the list goes.") },
        confirmButton = { TextButton(onClick = { app.library.deletePlaylist(id); confirmDelete = false; app.back() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
fun QueueScreen(app: AppState) {
    val ui by app.player.ui.collectAsState()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        item { Spacer(Modifier.height(24.dp)); Title("Queue") }
        ui.song?.let { s ->
            item { SectionTitle("Now playing") }
            item { SongRow(app, s, playing = true, onPlay = { app.player.toggle() }) }
        }
        if (ui.queued.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Next in queue", Modifier.weight(1f))
                    TextButton(onClick = { app.player.clearQueued() }) { Text("Clear") }
                }
            }
            itemsIndexed(ui.queued) { i, s ->
                SongRow(app, s, onPlay = { app.player.jumpToQueued(i) }) { close ->
                    DropdownMenuItem(text = { Text("Remove from queue") }, onClick = { app.player.removeQueued(i); close() })
                }
            }
        }
        if (ui.upcoming.isNotEmpty()) {
            item { SectionTitle(if (ui.shuffle) "Next (shuffled)" else "Next") }
            itemsIndexed(ui.upcoming) { _, s -> SongRow(app, s, onPlay = { app.player.jumpToUpcoming(s) }) }
        }
        if (ui.song == null) item { Empty("Nothing is playing.") }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
