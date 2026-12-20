/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.orpheon.desktop.core.LocalPlaylist
import app.orpheon.desktop.core.toSong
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

/** Asks for a picture (png, jpg, webp). */
suspend fun chooseImage(title: String): File? = withContext(Dispatchers.IO) {
    var chosen: File? = null
    javax.swing.SwingUtilities.invokeAndWait {
        val chooser = JFileChooser().apply {
            dialogTitle = title
            fileFilter = javax.swing.filechooser.FileNameExtensionFilter("Pictures", "png", "jpg", "jpeg", "webp", "bmp")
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
    var tab by remember(app.libraryTab) { mutableStateOf(app.libraryTab) }
    val tabs = listOf("Liked songs", "Playlists", "On this computer", "History")
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        Spacer(Modifier.height(24.dp))
        Title("Your library")
        TabRow(tab, Modifier.padding(top = 12.dp), containerColor = androidx.compose.ui.graphics.Color.Transparent) {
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
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    if (playlist == null) {
        Column(Modifier.fillMaxSize().padding(28.dp)) { Empty("This playlist does not exist any more.") }
        return
    }
    val playing = app.player.ui.collectAsState().value.song?.uri
    val songs = playlist.songs
    val minutes = songs.sumOf { it.durationMs } / 60_000
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        item {
            Spacer(Modifier.height(28.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Box(Modifier.clickable { editing = true }) { Cover(app, playlist.coverUrl(), 200.dp) }
                Spacer(Modifier.width(22.dp))
                Column(Modifier.weight(1f)) {
                    Text("Playlist", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(playlist.name, fontSize = 48.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, lineHeight = 54.sp)
                    if (playlist.description.isNotBlank()) Dim(playlist.description, Modifier.padding(top = 6.dp), maxLines = 2)
                    Dim("${songs.size} songs" + if (minutes > 0) " · $minutes min" else "", Modifier.padding(top = 6.dp))
                }
            }
            Row(Modifier.padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayButtons(app, songs)
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.clip(RoundedCornerShape(20.dp)).background(Palette.SurfaceHigh).clickable { adding = true }.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Icon(Ic.PLUS, Palette.Text, 14.dp); Spacer(Modifier.width(8.dp)); Text("Add songs", fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                Box {
                    IconBtn(Ic.MORE, { menu = true }, size = 24.dp)
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Edit name, description and picture") }, onClick = { menu = false; editing = true })
                        DropdownMenuItem(text = { Text("Delete playlist") }, onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
            if (songs.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Dim("#", Modifier.width(36.dp)); Spacer(Modifier.width(54.dp))
                    Dim("Title", Modifier.weight(1.4f)); Dim("Album", Modifier.weight(1f).padding(horizontal = 8.dp))
                    Spacer(Modifier.width(40.dp)); Dim("Time", Modifier.width(52.dp)); Spacer(Modifier.width(40.dp))
                }
                androidx.compose.material3.HorizontalDivider(color = Palette.SurfaceHigh)
            }
        }
        itemsIndexed(songs, key = { i, s -> "$i${s.uri}" }) { i, s ->
            SongRow(app, s, index = i, playing = playing == s.uri, onPlay = { app.player.play(songs, i) }) { close ->
                DropdownMenuItem(text = { Text("Move up") }, enabled = i > 0, onClick = { app.library.moveInPlaylist(id, i, i - 1); close() })
                DropdownMenuItem(text = { Text("Move down") }, enabled = i < songs.lastIndex, onClick = { app.library.moveInPlaylist(id, i, i + 1); close() })
                DropdownMenuItem(text = { Text("Remove from this playlist") }, onClick = { app.library.removeFromPlaylist(id, s.uri); close() })
            }
        }
        if (songs.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Let's find something for your playlist", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Dim("Search songs here, or use “Add to a playlist…” in the ⋯ menu of any song.", Modifier.padding(top = 6.dp), maxLines = 2)
                Button(onClick = { adding = true }, modifier = Modifier.padding(top = 16.dp)) { Text("Add songs") }
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
    if (editing) EditPlaylistDialog(app, playlist) { editing = false }
    if (adding) AddSongsDialog(app, playlist) { adding = false }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this playlist?") },
        text = { Text("The songs stay where they are; only the list goes.") },
        confirmButton = { TextButton(onClick = { app.library.deletePlaylist(id); confirmDelete = false; app.go(Route.Home) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun EditPlaylistDialog(app: AppState, playlist: LocalPlaylist, onClose: () -> Unit) {
    var name by remember { mutableStateOf(playlist.name) }
    var description by remember { mutableStateOf(playlist.description) }
    // null: keep the picture; "": remove it; else the file chosen.
    var cover by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Edit playlist") },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Cover(app, when (cover) { null -> playlist.coverUrl(); "" -> playlist.songs.firstOrNull()?.cover; else -> "file:$cover" }, 140.dp)
                    TextButton(onClick = {
                        scope.launch { chooseImage("Choose a picture")?.let { cover = it.absolutePath } }
                    }) { Text("Choose picture") }
                    TextButton(onClick = { cover = "" }) { Text("Remove picture") }
                }
                Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(description, { description = it }, maxLines = 4, label = { Text("Description") }, modifier = Modifier.fillMaxWidth().height(130.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { app.library.editPlaylist(playlist.id, name, description, cover); onClose() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** Search the public catalogues (and the music on this computer) and add songs to the playlist. */
@Composable
private fun AddSongsDialog(app: AppState, playlist: LocalPlaylist, onClose: () -> Unit) {
    val data by app.library.state.collectAsState()
    val current = data.playlists.firstOrNull { it.id == playlist.id } ?: playlist
    val local by app.local.songs.collectAsState()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) { results = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(400)
        loading = true
        val mine = local.filter { it.title.contains(q, true) || it.artist.contains(q, true) }.take(10)
        val online = withContext(Dispatchers.IO) {
            runCatching { app.catalogs.chain().tracks(q, 0, 25).items.map { it.toSong() } }.getOrDefault(emptyList())
        }
        results = mine + online
        loading = false
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Add songs to ${current.name}") },
        text = {
            Column(Modifier.width(520.dp)) {
                OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search songs") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Box(Modifier.height(340.dp).fillMaxWidth()) {
                    if (results.isEmpty()) Empty(if (loading) "Searching…" else "Type a song or an artist.")
                    LazyColumn(Modifier.fillMaxSize()) {
                        itemsIndexed(results, key = { i, s -> "$i${s.uri}" }) { _, s ->
                            val added = current.songs.any { it.uri == s.uri }
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Cover(app, s.cover, 40.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, fontSize = 14.sp)
                                    Dim(s.subtitle)
                                }
                                OutlinedButton(onClick = { app.library.addToPlaylist(current.id, listOf(s)) }, enabled = !added) { Text(if (added) "Added" else "Add") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } },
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
