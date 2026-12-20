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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.api.Album
import app.myspoti.api.Artist
import app.myspoti.api.ArtistPage
import app.myspoti.api.TopTrack
import app.myspoti.api.Track
import app.orpheon.desktop.AppState
import app.orpheon.desktop.Route
import app.orpheon.desktop.core.Card
import app.orpheon.desktop.core.Song
import app.orpheon.desktop.core.toCard
import app.orpheon.desktop.core.toSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

/** Runs [block] (off the UI thread) when [key] changes. */
@Composable
fun <T> rememberLoad(key: Any?, block: suspend () -> T): Load<T> {
    var state by remember(key) { mutableStateOf<Load<T>>(Load.Loading) }
    LaunchedEffect(key) {
        state = try {
            Load.Done(withContext(Dispatchers.IO) { block() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Load.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
    return state
}

@Composable
fun <T> LoadView(state: Load<T>, content: @Composable (T) -> Unit) {
    when (state) {
        is Load.Loading -> Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is Load.Failed -> Empty("No se pudo cargar: ${state.message}")
        is Load.Done -> content(state.value)
    }
}

/** Where a list of songs goes: one of the user's playlists, or a new one. */
@Composable
fun PlaylistPicker(app: AppState, songs: List<Song>, onClose: () -> Unit) {
    val data by app.library.state.collectAsState()
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Añadir a una lista") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                data.playlists.forEach { p ->
                    Text(
                        "${p.name}  ·  ${p.songs.size}",
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable {
                            app.library.addToPlaylist(p.id, songs); app.say("Añadida a ${p.name}"); onClose()
                        }.padding(10.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(name, { name = it }, label = { Text("Nueva lista") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                app.library.createPlaylist(name, songs); app.say("Lista «${name.trim()}» creada"); onClose()
            }) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } },
    )
}

private fun greeting(): String = when (java.time.LocalTime.now().hour) {
    in 5..11 -> "Buenos días"
    in 12..19 -> "Buenas tardes"
    else -> "Buenas noches"
}

/** Spotify's grid of shortcuts: liked songs and the playlists, two by two. */
@Composable
private fun QuickAccess(app: AppState) {
    val data by app.library.state.collectAsState()
    data class Tile(val title: String, val cover: String?, val liked: Boolean, val id: String?)
    val tiles = listOf(Tile("Canciones que te gustan", null, true, null)) + data.playlists.take(7).map { Tile(it.name, it.coverUrl(), false, it.id) }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { t ->
                    Row(
                        Modifier.weight(1f).height(56.dp).rowHover(RoundedCornerShape(6.dp)).background(Color(0x22FFFFFF))
                            .clickable { if (t.id != null) app.go(Route.Playlist(t.id)) else { app.libraryTab = 0; app.go(Route.Library) } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (t.liked) Box(Modifier.size(56.dp).background(Brush.linearGradient(listOf(Color(0xFF4500F5), Color(0xFF9A8CF5)))), contentAlignment = Alignment.Center) { Icon(Ic.HEART_FILLED, Color.White, 22.dp) }
                        else Cover(app, t.cover, 56.dp)
                        Text(t.title, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ---- Home ------------------------------------------------------------------------------------------------

@Composable
fun HomeScreen(app: AppState) {
    val data by app.library.state.collectAsState()
    val installed by app.extensions.installed.collectAsState()
    val hasAudio = installed.any { it.enabled && it.providesAudio }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        item { Spacer(Modifier.height(24.dp)); Title(greeting()) }
        item { QuickAccess(app) }
        if (!hasAudio) item {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(12.dp)).background(Palette.SurfaceHigh).padding(18.dp)) {
                Text("Un paso antes de la música", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Dim("Orpheon busca canciones en catálogos públicos; el sonido viene de extensiones de fuente de audio, que eliges tú. Las canciones de tus propias carpetas suenan sin ninguna.", maxLines = 4)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { app.go(Route.Extensions) }) { Text("Abrir Extensiones") }
                    TextButton(onClick = { app.go(Route.Library) }) { Text("Añadir carpetas de música") }
                }
            }
        }
        if (data.history.isNotEmpty()) {
            item { SectionTitle("Reproducido recientemente") }
            item {
                CardRow(app, data.history.take(20).map { Card(it.uri, it.title, it.artist, it.cover) }) { c ->
                    data.history.firstOrNull { it.uri == c.uri }?.let { app.player.playOne(it) }
                }
            }
        }
        if (data.liked.isNotEmpty()) {
            item { SectionTitle("Canciones que te gustan") }
            item { PlayButtons(app, data.liked) }
        }
        if (data.playlists.isNotEmpty()) {
            item { SectionTitle("Tus listas") }
            item {
                CardRow(app, data.playlists.map { Card(it.id, it.name, "${it.songs.size} canciones", it.songs.firstOrNull()?.cover) }) { c -> app.go(Route.Playlist(c.uri)) }
            }
        }
        if (data.history.isEmpty() && data.liked.isEmpty() && data.playlists.isEmpty()) {
            item { Empty("Busca una canción, un álbum o un artista para empezar.") }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ---- Search ----------------------------------------------------------------------------------------------

private class Found(val tracks: List<Track>, val albums: List<Album>, val artists: List<Artist>)

@Composable
fun SearchScreen(app: AppState) {
    val data by app.library.state.collectAsState()
    val query = app.searchText
    var submitted by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(0) }
    // Typing waits a moment before it searches.
    LaunchedEffect(query) {
        delay(400)
        submitted = query.trim()
        if (submitted.length >= 2) app.library.searched(submitted)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        Spacer(Modifier.height(24.dp))
        if (submitted.length < 2) {
            if (data.recentSearches.isEmpty()) Empty("Escribe en el buscador de arriba: canciones, álbumes o artistas.")
            if (data.recentSearches.isNotEmpty()) {
                SectionTitle("Búsquedas recientes")
                data.recentSearches.forEach { q -> Text(q, Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { app.searchText = q }.padding(10.dp)) }
                TextButton(onClick = { app.library.clearSearches() }) { Text("Borrar") }
            }
            return@Column
        }
        val result = rememberLoad(submitted to app.settings.state.value.providerOrder) {
            val chain = app.catalogs.chain()
            Found(
                runCatching { chain.tracks(submitted, 0, 30).items }.getOrDefault(emptyList()),
                runCatching { chain.albums(submitted, 0, 20).items }.getOrDefault(emptyList()),
                runCatching { chain.artists(submitted, 0, 20).items }.getOrDefault(emptyList()),
            )
        }
        TabRow(tab, Modifier.padding(top = 12.dp), containerColor = androidx.compose.ui.graphics.Color.Transparent) {
            listOf("Canciones", "Álbumes", "Artistas").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        LoadView(result) { f ->
            when (tab) {
                0 -> {
                    val songs = f.tracks.map { it.toSong() }
                    if (songs.isEmpty()) Empty("No se encontraron canciones")
                    else LazyColumn { itemsIndexed(songs, key = { i, s -> "$i${s.uri}" }) { i, s ->
                        SongRow(app, s, index = i, playing = app.player.ui.collectAsState().value.song?.uri == s.uri, onPlay = { app.player.play(songs, i) })
                    } }
                }
                1 -> if (f.albums.isEmpty()) Empty("No se encontraron álbumes") else AlbumGrid(app, f.albums.map { it.toCard() }) { app.go(Route.Album(it.uri)) }
                else -> if (f.artists.isEmpty()) Empty("No se encontraron artistas") else AlbumGrid(app, f.artists.map { it.toCard() }) { app.go(Route.Artist(it.uri)) }
            }
        }
    }
}

@Composable
fun AlbumGrid(app: AppState, cards: List<Card>, onClick: (Card) -> Unit) {
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        androidx.compose.foundation.lazy.grid.GridCells.Adaptive(168.dp),
        Modifier.fillMaxSize().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(cards, key = { it.uri }) { c -> CardView(app, c, onClick) }
    }
}

// ---- Album and artist ------------------------------------------------------------------------------------

@Composable
fun BackBar(app: AppState) {
    // The back arrow lives in the top bar now.
    Spacer(Modifier.height(24.dp))
}

@Composable
fun AlbumScreen(app: AppState, uri: String) {
    val state = rememberLoad(uri) {
        val chain = app.catalogs.chain()
        val album = chain.album(uri)
        val cover = album.images.firstOrNull()?.url
        album to chain.albumTracks(uri, 0, 200).items.map { t -> t.toSong().let { if (it.cover == null) it.copy(cover = cover) else it } }
    }
    val playing = app.player.ui.collectAsState().value.song?.uri
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        BackBar(app)
        LoadView(state) { (album, songs) ->
            LazyColumn {
                item {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Cover(app, album.images.firstOrNull()?.url, 200.dp)
                        Spacer(Modifier.width(22.dp))
                        Column {
                            Dim(album.type.uppercase())
                            Title(album.name)
                            Text(
                                album.artists.joinToString(", ") { it.name },
                                Modifier.clickable { album.artists.firstOrNull()?.let { a -> app.go(Route.Artist(a.uri)) } },
                                color = Palette.Accent,
                            )
                            Dim(listOfNotNull(album.releaseDate?.take(4), "${album.trackCount} canciones", album.label).joinToString(" · "))
                        }
                    }
                    PlayButtons(app, songs, Modifier.padding(vertical = 18.dp))
                }
                itemsIndexed(songs, key = { i, s -> "$i${s.uri}" }) { i, s ->
                    SongRow(app, s, index = i, playing = playing == s.uri, onPlay = { app.player.play(songs, i) })
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
fun ArtistScreen(app: AppState, uri: String) {
    val state = rememberLoad(uri) {
        val chain = app.catalogs.chain()
        runCatching { chain.artistPage(uri) }.getOrElse {
            val artist = chain.artist(uri)
            ArtistPage(
                artist, null, emptyList(),
                runCatching { chain.artistTopTracks(uri) }.getOrDefault(emptyList()).map { TopTrack(it, null) },
                runCatching { chain.discography(uri, 0, 30).items }.getOrDefault(emptyList()),
                emptyList(), runCatching { chain.relatedArtists(uri) }.getOrDefault(emptyList()),
            )
        }
    }
    val playing = app.player.ui.collectAsState().value.song?.uri
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        BackBar(app)
        LoadView(state) { page ->
            val songs = page.topTracks.map { it.track.toSong() }
            LazyColumn {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Cover(app, page.artist.images.firstOrNull()?.url, 160.dp, round = true)
                        Spacer(Modifier.width(22.dp))
                        Column {
                            Title(page.artist.name)
                            page.artist.monthlyListeners?.let { Dim("%,d oyentes mensuales".format(it)) }
                            PlayButtons(app, songs, Modifier.padding(top = 14.dp))
                        }
                    }
                }
                if (songs.isNotEmpty()) {
                    item { SectionTitle("Populares") }
                    itemsIndexed(songs.take(10), key = { i, s -> "$i${s.uri}" }) { i, s ->
                        SongRow(app, s, index = i, playing = playing == s.uri, onPlay = { app.player.play(songs, i) })
                    }
                }
                if (page.popularReleases.isNotEmpty()) {
                    item { SectionTitle("Álbumes") }
                    item { CardRow(app, page.popularReleases.map { it.toCard() }) { app.go(Route.Album(it.uri)) } }
                }
                if (page.related.isNotEmpty()) {
                    item { SectionTitle("A los fans también les gusta") }
                    item { CardRow(app, page.related.map { it.toCard() }) { app.go(Route.Artist(it.uri)) } }
                }
                page.biography?.takeIf { it.isNotBlank() }?.let { bio ->
                    item { SectionTitle("Acerca de"); Text(bio.replace(Regex("<[^>]+>"), ""), fontSize = 14.sp, color = Palette.TextDim) }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
