/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orpheon.desktop.AppState
import app.orpheon.desktop.Route
import app.orpheon.desktop.audio.Equalizer
import app.orpheon.desktop.core.Lrc
import app.orpheon.desktop.core.LyricsState
import app.orpheon.desktop.core.PlayerUi
import app.orpheon.desktop.core.RepeatMode
import kotlinx.coroutines.delay

@Composable
private fun Glyph(text: String, onClick: () -> Unit, active: Boolean = false, size: Int = 20, enabled: Boolean = true) {
    Text(
        text,
        Modifier.clip(CircleShape).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        color = if (!enabled) Palette.TextDim.copy(alpha = 0.4f) else if (active) Palette.Accent else Palette.Text,
        fontSize = size.sp,
    )
}

/** The seek bar with the time on both sides; it asks the engine for the position four times a second. */
@Composable
fun SeekBar(app: AppState, ui: PlayerUi, modifier: Modifier = Modifier) {
    var pos by remember { mutableStateOf(0L) }
    var drag by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(Unit) {
        while (true) { pos = app.player.positionMs(); delay(250) }
    }
    val duration = ui.durationMs.coerceAtLeast(1)
    val shown = drag?.let { (it * duration).toLong() } ?: pos
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Dim(formatTime(shown), Modifier.width(46.dp))
        Slider(
            value = drag ?: (pos.toFloat() / duration).coerceIn(0f, 1f),
            onValueChange = { drag = it },
            onValueChangeFinished = {
                drag?.let { app.player.seek((it * duration).toLong()); pos = (it * duration).toLong() }
                drag = null
            },
            modifier = Modifier.weight(1f),
            enabled = ui.song != null && ui.durationMs > 0,
        )
        Dim(formatTime(ui.durationMs), Modifier.width(46.dp))
    }
}

@Composable
fun TransportControls(app: AppState, ui: PlayerUi, big: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Glyph("🔀", { app.player.setShuffle(!ui.shuffle) }, active = ui.shuffle)
        Glyph("⏮", { app.player.previous() }, size = if (big) 26 else 20)
        Box(Modifier.padding(horizontal = 6.dp).clip(CircleShape).background(Palette.Text).clickable { app.player.toggle() }, contentAlignment = Alignment.Center) {
            if (ui.buffering) CircularProgressIndicator(Modifier.padding(10.dp).width(if (big) 28.dp else 20.dp).height(if (big) 28.dp else 20.dp), color = Palette.Background, strokeWidth = 2.dp)
            else Text(if (ui.playing) "⏸" else "▶", Modifier.padding(horizontal = if (big) 18.dp else 12.dp, vertical = if (big) 10.dp else 6.dp), color = Palette.Background, fontSize = if (big) 24.sp else 18.sp)
        }
        Glyph("⏭", { app.player.next() }, size = if (big) 26 else 20)
        Glyph(if (ui.repeat == RepeatMode.ONE) "🔂" else "🔁", { app.player.cycleRepeat() }, active = ui.repeat != RepeatMode.OFF)
    }
}

/** The bar at the bottom of the window. */
@Composable
fun PlayerBar(app: AppState) {
    val ui by app.player.ui.collectAsState()
    val library by app.library.state.collectAsState()
    var eq by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(96.dp).background(Palette.Sidebar).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: the song.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            val song = ui.song
            if (song != null) {
                Box(Modifier.clickable { app.nowPlayingOpen = true }) { Cover(app, song.cover, 60.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, modifier = Modifier.clickable { app.nowPlayingOpen = true })
                    Dim(song.artist)
                    ui.sourceLabel?.let { Dim(it + (ui.formatLabel?.let { f -> " · $f" } ?: ""), maxLines = 1) }
                }
                val liked = library.liked.any { it.uri == song.uri }
                Glyph(if (liked) "♥" else "♡", { app.library.toggleLike(song) }, active = liked)
            } else Dim("Nothing playing")
        }
        // Centre: controls.
        Column(Modifier.weight(1.4f), horizontalAlignment = Alignment.CenterHorizontally) {
            TransportControls(app, ui)
            SeekBar(app, ui, Modifier.fillMaxWidth())
        }
        // Right: lyrics, queue, volume.
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Glyph("🎤", { app.nowPlayingOpen = !app.nowPlayingOpen }, active = app.nowPlayingOpen, enabled = ui.song != null)
            Glyph("☰", { app.go(Route.Queue) }, active = app.route == Route.Queue)
            Box {
                Glyph("⏲", { sleepMenu = true }, active = ui.sleepAtMs > 0)
                DropdownMenu(sleepMenu, { sleepMenu = false }) {
                    listOf(15, 30, 45, 60, 90).forEach { m ->
                        DropdownMenuItem(text = { Text("Pause in $m minutes") }, onClick = { app.player.setSleepTimer(m); sleepMenu = false })
                    }
                    if (ui.sleepAtMs > 0) DropdownMenuItem(text = { Text("Turn the timer off") }, onClick = { app.player.setSleepTimer(0); sleepMenu = false })
                }
            }
            Glyph("🎚", { eq = true }, active = app.settings.state.collectAsState().value.eqEnabled)
            Glyph(if (ui.volume == 0f) "🔇" else "🔊", { app.player.setVolume(if (ui.volume == 0f) 0.8f else 0f) })
            Slider(ui.volume, { app.player.setVolume(it) }, Modifier.width(110.dp))
        }
    }
    if (eq) EqualizerDialog(app) { eq = false }
}

@Composable
fun EqualizerDialog(app: AppState, onClose: () -> Unit) {
    val settings by app.settings.state.collectAsState()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Equalizer", Modifier.weight(1f))
            Switch(settings.eqEnabled, { on -> app.settings.update { it.copy(eqEnabled = on) }; app.player.refreshEqualizer() })
        } },
        text = {
            Column(Modifier.width(420.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Equalizer.PRESETS.keys.take(4).forEach { name ->
                        FilterChip(false, { app.settings.update { it.copy(eqGains = Equalizer.PRESETS.getValue(name).toList(), eqEnabled = true) }; app.player.refreshEqualizer() }, label = { Text(name, fontSize = 12.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Equalizer.PRESETS.keys.drop(4).forEach { name ->
                        FilterChip(false, { app.settings.update { it.copy(eqGains = Equalizer.PRESETS.getValue(name).toList(), eqEnabled = true) }; app.player.refreshEqualizer() }, label = { Text(name, fontSize = 12.sp) })
                    }
                }
                Equalizer.LABELS.forEachIndexed { i, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dim("$label Hz", Modifier.width(64.dp))
                        Slider(
                            value = settings.eqGains.getOrElse(i) { 0f },
                            onValueChange = { v ->
                                app.settings.update { s -> s.copy(eqGains = s.eqGains.toMutableList().also { it[i] = v }) }
                                app.player.refreshEqualizer()
                            },
                            valueRange = -Equalizer.MAX_DB..Equalizer.MAX_DB,
                            modifier = Modifier.weight(1f),
                        )
                        Dim("%+.0f dB".format(settings.eqGains.getOrElse(i) { 0f }), Modifier.width(54.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

/** The full player: the cover large and blurred behind, the words beside it. */
@Composable
fun NowPlayingOverlay(app: AppState) {
    val ui by app.player.ui.collectAsState()
    val immersive = app.settings.state.collectAsState().value.immersive
    var background by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(ui.song?.cover) { background = ui.song?.cover?.let { app.images.load(it) } }
    Box(Modifier.fillMaxSize().background(Palette.Background)) {
        val bg = background
        if (immersive && bg != null) {
            Image(bg, null, Modifier.fillMaxSize().blur(80.dp), contentScale = ContentScale.Crop, alpha = 0.55f)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        }
        Column(Modifier.fillMaxSize().padding(28.dp)) {
            Row { TextButton(onClick = { app.nowPlayingOpen = false }) { Text("⌄  Close", color = Palette.Text) } }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Cover(app, ui.song?.cover, 340.dp)
                    Spacer(Modifier.height(22.dp))
                    Text(ui.song?.title.orEmpty(), fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center)
                    Text(ui.song?.artist.orEmpty(), Modifier.clickable { ui.song?.artistUri?.let { app.go(Route.Artist(it)) } }, color = Palette.TextDim, fontSize = 16.sp)
                    ui.sourceLabel?.let { Dim(it) }
                    Spacer(Modifier.height(10.dp))
                    SeekBar(app, ui, Modifier.fillMaxWidth(0.85f))
                    TransportControls(app, ui, big = true)
                    ui.error?.let { Text(it, color = Palette.Danger, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp)) }
                }
                Box(Modifier.weight(1.2f).fillMaxHeight()) { LyricsView(app, ui) }
            }
        }
    }
}

@Composable
fun LyricsView(app: AppState, ui: PlayerUi) {
    when (val state = ui.lyrics) {
        LyricsState.Idle -> Unit
        LyricsState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        LyricsState.None -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Dim("No lyrics found for this song.") }
        is LyricsState.Found -> {
            val lyrics = state.lyrics
            val list = rememberLazyListState()
            var active by remember(lyrics) { mutableStateOf(-1) }
            LaunchedEffect(lyrics) {
                while (lyrics.synced) {
                    val now = Lrc.activeIndex(lyrics.lines, app.player.positionMs())
                    if (now != active) {
                        active = now
                        if (now >= 0) runCatching { list.animateScrollToItem((now - 3).coerceAtLeast(0)) }
                    }
                    delay(150)
                }
            }
            Column {
                Dim("Lyrics · ${lyrics.provider}")
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 24.dp)) {
                    itemsIndexed(lyrics.lines) { i, line ->
                        val current = lyrics.synced && i == active
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = lyrics.synced) { app.player.seek(line.timeMs) }
                                .padding(vertical = 6.dp, horizontal = 8.dp),
                        ) {
                            Text(
                                line.text.ifBlank { "♪" },
                                fontSize = if (current) 28.sp else 22.sp,
                                fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (!lyrics.synced || current) Palette.Text else Palette.Text.copy(alpha = 0.38f),
                            )
                            line.translation?.takeIf { it.isNotBlank() }?.let { Dim(it) }
                        }
                    }
                }
            }
        }
    }
}
