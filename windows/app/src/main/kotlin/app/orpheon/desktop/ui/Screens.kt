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
        is Load.Failed -> Empty("Could not load: ${state.message}")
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
        title = { Text("Add to a playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                data.playlists.forEach { p ->
                    Text(
                        "${p.name}  ·  ${p.songs.size}",
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable {
                            app.library.addToPlaylist(p.id, songs); app.say("Added to ${p.name}"); onClose()
                        }.padding(10.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(name, { name = it }, label = { Text("New playlist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                app.library.createPlaylist(name, songs); app.say("Playlist “${name.trim()}” created"); onClose()
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

// ---- Home ------------------------------------------------------------------------------------------------

@Composable
fun HomeScreen(app: AppState) {
    val data by app.library.state.collectAsState()
    val installed by app.extensions.installed.collectAsState()
    val hasAudio = installed.any { it.enabled && it.providesAudio }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        item { Spacer(Modifier.height(24.dp)); Title("Good to see you") }
        if (!hasAudio) item {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(12.dp)).background(Palette.SurfaceHigh).padding(18.dp)) {
                Text("One step before the music", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Dim("Orpheon finds songs in public catalogues; the sound comes from audio-source extensions, which you choose. Songs from your own folders play without one.", maxLines = 4)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { app.go(Route.Extensions) }) { Text("Open Extensions") }
                    TextButton(onClick = { app.go(Route.Library) }) { Text("Add music folders") }
                }
            }
        }
        if (data.history.isNotEmpty()) {
            item { SectionTitle("Recently played") }
            item {
                CardRow(app, data.history.take(20).map { Card(it.uri, it.title, it.artist, it.cover) }) { c ->
                    data.history.firstOrNull { it.uri == c.uri }?.let { app.player.playOne(it) }
                }
            }
        }
        if (data.liked.isNotEmpty()) {
            item { SectionTitle("Liked songs") }
            item { PlayButtons(app, data.liked) }
        }
        if (data.playlists.isNotEmpty()) {
            item { SectionTitle("Your playlists") }
            item {
                CardRow(app, data.playlists.map { Card(it.id, it.name, "${it.songs.size} songs", it.songs.firstOrNull()?.cover) }) { c -> app.go(Route.Playlist(c.uri)) }
            }
        }
        if (data.history.isEmpty() && data.liked.isEmpty() && data.playlists.isEmpty()) {
            item { Empty("Search for a song, an album or an artist to begin.") }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ---- Search ----------------------------------------------------------------------------------------------

private class Found(val tracks: List<Track>, val albums: List<Album>, val artists: List<Artist>)

@Composable
fun SearchScreen(app: AppState) {
    val data by app.library.state.collectAsState()
    var query by remember { mutableStateOf("") }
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
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Songs, albums, artists") },
            trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("✕") } },
        )
        if (submitted.length < 2) {
            if (data.recentSearches.isNotEmpty()) {
                SectionTitle("Recent searches")
                data.recentSearches.forEach { q -> Text(q, Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { query = q }.padding(10.dp)) }
                TextButton(onClick = { app.library.clearSearches() }) { Text("Clear") }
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
        TabRow(tab, Modifier.padding(top = 12.dp), containerColor = Palette.Background) {
            listOf("Songs", "Albums", "Artists").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        LoadView(result) { f ->
            when (tab) {
                0 -> {
                    val songs = f.tracks.map { it.toSong() }
                    if (songs.isEmpty()) Empty("No songs found")
                    else LazyColumn { itemsIndexed(songs, key = { i, s -> "$i${s.uri}" }) { i, s ->
                        SongRow(app, s, index = i, playing = app.player.ui.collectAsState().value.song?.uri == s.uri, onPlay = { app.player.play(songs, i) })
                    } }
                }
                1 -> if (f.albums.isEmpty()) Empty("No albums found") else AlbumGrid(app, f.albums.map { it.toCard() }) { app.go(Route.Album(it.uri)) }
                else -> if (f.artists.isEmpty()) Empty("No artists found") else AlbumGrid(app, f.artists.map { it.toCard() }) { app.go(Route.Artist(it.uri)) }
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
    if (app.canGoBack) TextButton(onClick = { app.back() }, modifier = Modifier.padding(top = 12.dp)) { Text("← Back") }
    else Spacer(Modifier.height(24.dp))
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
                            Dim(listOfNotNull(album.releaseDate?.take(4), "${album.trackCount} songs", album.label).joinToString(" · "))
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
                            page.artist.monthlyListeners?.let { Dim("%,d monthly listeners".format(it)) }
                            PlayButtons(app, songs, Modifier.padding(top = 14.dp))
                        }
                    }
                }
                if (songs.isNotEmpty()) {
                    item { SectionTitle("Popular") }
                    itemsIndexed(songs.take(10), key = { i, s -> "$i${s.uri}" }) { i, s ->
                        SongRow(app, s, index = i, playing = playing == s.uri, onPlay = { app.player.play(songs, i) })
                    }
                }
                if (page.popularReleases.isNotEmpty()) {
                    item { SectionTitle("Albums") }
                    item { CardRow(app, page.popularReleases.map { it.toCard() }) { app.go(Route.Album(it.uri)) } }
                }
                if (page.related.isNotEmpty()) {
                    item { SectionTitle("Fans also like") }
                    item { CardRow(app, page.related.map { it.toCard() }) { app.go(Route.Artist(it.uri)) } }
                }
                page.biography?.takeIf { it.isNotBlank() }?.let { bio ->
                    item { SectionTitle("About"); Text(bio.replace(Regex("<[^>]+>"), ""), fontSize = 14.sp, color = Palette.TextDim) }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
