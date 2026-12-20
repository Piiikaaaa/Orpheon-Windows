/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orpheon.desktop.AppState
import app.orpheon.desktop.Route
import app.orpheon.desktop.core.Card
import app.orpheon.desktop.core.Song

/** The picture of a playlist: the one the user chose, else the cover of its first song. */
fun app.orpheon.desktop.core.LocalPlaylist.coverUrl(): String? = coverFile?.let { "file:$it" } ?: songs.firstOrNull()?.cover

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** A cover from [url] (or a placeholder while it loads or when there is none). */
@Composable
fun Cover(app: AppState, url: String?, size: Dp, round: Boolean = false, modifier: Modifier = Modifier) {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) { bitmap = if (url == null) null else app.images.load(url) }
    val shape = if (round) CircleShape else RoundedCornerShape(8.dp)
    Box(
        modifier.size(size).clip(shape).background(Palette.SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        val b = bitmap
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(if (round) "♫" else "♪", color = Palette.TextDim, fontSize = (size.value / 3).sp)
    }
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 22.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

@Composable
fun Dim(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) =
    Text(text, modifier, color = Palette.TextDim, fontSize = 13.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun Empty(text: String, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { Dim(text, maxLines = 4) }

/** A row of cards (albums, artists, playlists) that scrolls sideways. */
@Composable
fun CardRow(app: AppState, cards: List<Card>, onClick: (Card) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(cards, key = { it.uri }) { c -> CardView(app, c, onClick) }
    }
}

@Composable
fun CardView(app: AppState, c: Card, onClick: (Card) -> Unit) {
    Column(
        Modifier.width(168.dp).rowHover(RoundedCornerShape(8.dp)).clickable { onClick(c) }.padding(10.dp),
        horizontalAlignment = if (c.round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Cover(app, c.cover, 148.dp, round = c.round)
        Spacer(Modifier.height(8.dp))
        Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        Dim(c.subtitle)
    }
}

/** One song in a list: number (a play button under the pointer), cover, title, artist, album, a heart, time and a menu. */
@Composable
fun SongRow(
    app: AppState,
    song: Song,
    index: Int? = null,
    playing: Boolean = false,
    onPlay: () -> Unit,
    extraMenu: @Composable (close: () -> Unit) -> Unit = {},
) {
    val library by app.library.state.collectAsState()
    val liked = library.liked.any { it.uri == song.uri }
    var menu by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(false) }
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (hovered) Palette.Hover else Color.Transparent)
            .hoverable(src).clickable(onClick = onPlay).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) {
                when {
                    hovered -> Icon(Ic.PLAY, Palette.Text, 14.dp)
                    playing -> Text("♪", color = Palette.Accent, fontSize = 14.sp)
                    else -> Text("${index + 1}", color = Palette.TextDim, fontSize = 14.sp)
                }
            }
        }
        Cover(app, song.cover, 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1.4f)) {
            Text(
                song.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (playing) Palette.Accent else Palette.Text, fontWeight = FontWeight.Medium, fontSize = 15.sp,
            )
            Text(
                song.artist, Modifier.clickable(enabled = song.artistUri != null) { song.artistUri?.let { app.go(Route.Artist(it)) } },
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.TextDim, fontSize = 13.sp,
            )
        }
        if (index != null) Text(
            song.album, Modifier.weight(1f).padding(horizontal = 8.dp).clickable(enabled = song.albumUri != null) { song.albumUri?.let { app.go(Route.Album(it)) } },
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.TextDim, fontSize = 13.sp,
        )
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
            if (liked || hovered) IconBtn(if (liked) Ic.HEART_FILLED else Ic.HEART, { app.library.toggleLike(song) }, active = liked, size = 18.dp)
        }
        Box(Modifier.width(52.dp), contentAlignment = Alignment.CenterEnd) { if (song.durationMs > 0) Dim(formatTime(song.durationMs)) }
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
            if (hovered || menu) IconBtn(Ic.MORE, { menu = true }, size = 18.dp)
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text("Reproducir a continuación") }, onClick = { app.player.playNext(listOf(song)); app.say("Sonará a continuación"); menu = false })
                DropdownMenuItem(text = { Text("Añadir a la cola") }, onClick = { app.player.addToQueue(listOf(song)); app.say("Añadida a la cola"); menu = false })
                DropdownMenuItem(text = { Text("Añadir a una lista…") }, onClick = { menu = false; pick = true })
                song.albumUri?.let { uri -> DropdownMenuItem(text = { Text("Ir al álbum") }, onClick = { menu = false; app.go(Route.Album(uri)) }) }
                song.artistUri?.let { uri -> DropdownMenuItem(text = { Text("Ir al artista") }, onClick = { menu = false; app.go(Route.Artist(uri)) }) }
                extraMenu { menu = false }
            }
        }
    }
    if (pick) PlaylistPicker(app, listOf(song)) { pick = false }
}

/** The big green play button, shuffle and "add to queue" of a list. */
@Composable
fun PlayButtons(app: AppState, songs: List<Song>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(if (songs.isEmpty()) Palette.SurfaceHigh else Palette.Accent).clickable(enabled = songs.isNotEmpty()) { app.player.play(songs, 0) },
            contentAlignment = Alignment.Center,
        ) { Icon(Ic.PLAY, Palette.OnAccent, 26.dp) }
        IconBtn(Ic.SHUFFLE, { app.player.shufflePlay(songs) }, enabled = songs.isNotEmpty(), size = 28.dp)
        IconBtn(Ic.QUEUE, { app.player.addToQueue(songs); app.say("Añadida a la cola") }, enabled = songs.isNotEmpty(), size = 26.dp)
    }
}
