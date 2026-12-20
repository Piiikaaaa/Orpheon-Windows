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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toPixelMap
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

private val SeekColors
    @Composable get() = androidx.compose.material3.SliderDefaults.colors(
        thumbColor = Palette.Text, activeTrackColor = Palette.Text, inactiveTrackColor = Color(0xFF4D4D4D),
        disabledThumbColor = Color(0xFF4D4D4D), disabledActiveTrackColor = Color(0xFF4D4D4D), disabledInactiveTrackColor = Color(0xFF2A2A2A),
    )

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
            modifier = Modifier.weight(1f).height(16.dp),
            enabled = ui.song != null && ui.durationMs > 0,
            colors = SeekColors,
        )
        Dim(formatTime(ui.durationMs), Modifier.width(46.dp), )
    }
}

@Composable
fun TransportControls(app: AppState, ui: PlayerUi, big: Boolean = false) {
    val icon = if (big) 24.dp else 20.dp
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (big) 10.dp else 4.dp)) {
        IconBtn(Ic.SHUFFLE, { app.player.setShuffle(!ui.shuffle) }, active = ui.shuffle, size = icon)
        IconBtn(Ic.PREV, { app.player.previous() }, tint = Palette.Text, size = icon)
        val d = if (big) 56.dp else 36.dp
        Box(Modifier.size(d).clip(CircleShape).background(Palette.Text).clickable { app.player.toggle() }, contentAlignment = Alignment.Center) {
            if (ui.buffering) CircularProgressIndicator(Modifier.size(d / 2), color = Palette.Background, strokeWidth = 2.dp)
            else Icon(if (ui.playing) Ic.PAUSE else Ic.PLAY, Palette.Background, d / 2)
        }
        IconBtn(Ic.NEXT, { app.player.next() }, tint = Palette.Text, size = icon)
        Box(contentAlignment = Alignment.Center) {
            IconBtn(Ic.REPEAT, { app.player.cycleRepeat() }, active = ui.repeat != RepeatMode.OFF, size = icon)
            if (ui.repeat == RepeatMode.ONE) Text("1", color = Palette.Accent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** The bar at the bottom of the window. */
@Composable
fun PlayerBar(app: AppState) {
    val ui by app.player.ui.collectAsState()
    val library by app.library.state.collectAsState()
    var eq by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(76.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // Left: the song.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            val song = ui.song
            if (song != null) {
                Box(Modifier.clickable { app.rightPanelOpen = true; app.nowPlayingOpen = false }) { Cover(app, song.cover, 56.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.clickable { song.albumUri?.let { app.go(Route.Album(it)) } })
                    Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.TextDim, fontSize = 12.sp, modifier = Modifier.clickable { song.artistUri?.let { app.go(Route.Artist(it)) } })
                }
                val liked = library.liked.any { it.uri == song.uri }
                IconBtn(if (liked) Ic.HEART_FILLED else Ic.HEART, { app.library.toggleLike(song) }, active = liked, size = 18.dp)
            }
        }
        // Centre: controls and the seek bar.
        Column(Modifier.weight(1.5f).widthIn(max = 640.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TransportControls(app, ui)
            SeekBar(app, ui, Modifier.fillMaxWidth())
        }
        // Right: lyrics, queue, more, volume, full screen.
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.LYRICS, { app.nowPlayingOpen = !app.nowPlayingOpen }, active = app.nowPlayingOpen, enabled = ui.song != null)
            IconBtn(Ic.QUEUE, { app.go(Route.Queue) }, active = app.route == Route.Queue)
            Box {
                IconBtn(Ic.MORE, { more = true }, active = ui.sleepAtMs > 0 || app.settings.state.collectAsState().value.eqEnabled)
                DropdownMenu(more, { more = false }) {
                    DropdownMenuItem(text = { Text("Ecualizador…") }, onClick = { more = false; eq = true })
                    listOf(15, 30, 45, 60, 90).forEach { m ->
                        DropdownMenuItem(text = { Text("Pausar en $m minutos") }, onClick = { app.player.setSleepTimer(m); more = false })
                    }
                    if (ui.sleepAtMs > 0) DropdownMenuItem(text = { Text("Quitar el temporizador de sueño") }, onClick = { app.player.setSleepTimer(0); more = false })
                }
            }
            IconBtn(if (ui.volume == 0f) Ic.MUTE else Ic.VOLUME, { app.player.setVolume(if (ui.volume == 0f) 0.8f else 0f) })
            Slider(ui.volume, { app.player.setVolume(it) }, Modifier.width(100.dp).height(16.dp), colors = SeekColors)
            IconBtn(Ic.PANEL, { app.rightPanelOpen = !app.rightPanelOpen }, active = app.rightPanelOpen && !app.nowPlayingOpen)
            IconBtn(Ic.EXPAND, { app.nowPlayingOpen = !app.nowPlayingOpen }, enabled = ui.song != null)
        }
    }
    if (eq) EqualizerDialog(app) { eq = false }
}

/** The panel on the right: the cover, the title, a preview of the lyrics (from the extensions) and what comes next. */
@Composable
fun NowPlayingPanel(app: AppState) {
    val ui by app.player.ui.collectAsState()
    val library by app.library.state.collectAsState()
    val song = ui.song ?: return
    var bitmap by remember(song.cover) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(song.cover) { bitmap = song.cover?.let { app.images.load(it) } }
    val tint = remember(bitmap) { bitmap?.let { dominantColor(it) } ?: Color(0xFF3A3A3A) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint, Palette.Panel), endY = 760f))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(song.album.ifBlank { "Reproduciendo" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                IconBtn(Ic.CLOSE, { app.rightPanelOpen = false }, size = 14.dp)
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().clickable { app.nowPlayingOpen = true }, contentAlignment = Alignment.Center) { Cover(app, song.cover, 300.dp) }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(song.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(song.artist, Modifier.clickable { song.artistUri?.let { app.go(Route.Artist(it)) } }, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.TextDim, fontSize = 15.sp)
                }
                val liked = library.liked.any { it.uri == song.uri }
                IconBtn(if (liked) Ic.HEART_FILLED else Ic.HEART, { app.library.toggleLike(song) }, active = liked, size = 22.dp)
            }
            ui.error?.let { Text(it, color = Palette.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
            ui.sourceLabel?.let { Dim(it + (ui.formatLabel?.let { f -> " · $f" } ?: ""), Modifier.padding(top = 4.dp), maxLines = 2) }
            Spacer(Modifier.height(18.dp))
            LyricsCard(app, ui, tint)
            val next = (ui.queued + ui.upcoming).take(3)
            if (next.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("A continuación en la cola", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Abrir la cola", Modifier.clip(RoundedCornerShape(4.dp)).clickable { app.go(Route.Queue) }.padding(4.dp), color = Palette.TextDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(6.dp))
                next.forEachIndexed { i, s ->
                    Row(Modifier.fillMaxWidth().rowHover().clickable { if (i < ui.queued.size) app.player.jumpToQueued(i) else app.player.jumpToUpcoming(s) }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(app, s.cover, 40.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                            Dim(s.artist)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** A card of lyrics over the cover's colour: the line being sung and the next ones; a click opens the full lyrics. */
@Composable
private fun LyricsCard(app: AppState, ui: PlayerUi, tint: Color) {
    val card = lerp(tint, Color.Black, 0.25f)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(card).clickable { app.nowPlayingOpen = true }.padding(16.dp),
    ) {
        Text("Vista previa de la letra", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(10.dp))
        when (val state = ui.lyrics) {
            LyricsState.Idle -> Dim("La letra aparece aquí cuando una extensión de letras la tiene.", maxLines = 3)
            LyricsState.Loading -> Dim("Buscando la letra…")
            LyricsState.None -> Column {
                Text("No hay letra para esta canción.", fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                Text("La letra viene de extensiones: añade una extensión de letras en Extensiones → Tienda.", color = Palette.TextDim, fontSize = 13.sp)
                Text("Abrir la Tienda", Modifier.padding(top = 8.dp).clip(RoundedCornerShape(4.dp)).clickable { app.go(Route.Extensions) }.padding(4.dp), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            is LyricsState.Found -> {
                val lyrics = state.lyrics
                var active by remember(lyrics) { mutableStateOf(-1) }
                LaunchedEffect(lyrics) {
                    while (lyrics.synced) {
                        active = Lrc.activeIndex(lyrics.lines, app.player.positionMs())
                        delay(200)
                    }
                }
                val from = if (lyrics.synced) active.coerceAtLeast(0) else 0
                lyrics.lines.drop(from).filter { it.text.isNotBlank() }.take(4).forEachIndexed { i, line ->
                    Text(
                        line.text, Modifier.padding(vertical = 3.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp,
                        color = if (!lyrics.synced || (i == 0 && active >= 0)) Palette.Text else Palette.Text.copy(alpha = 0.55f),
                    )
                }
                Dim("Letra · ${lyrics.provider}", Modifier.padding(top = 10.dp))
            }
        }
    }
}

/** The main colour of a cover, darkened, for the panel's background. */
private fun dominantColor(b: ImageBitmap): Color = runCatching {
    val map = b.toPixelMap()
    var r = 0.0; var g = 0.0; var bl = 0.0; var n = 0
    var y = 0
    while (y < map.height) {
        var x = 0
        while (x < map.width) { val c = map[x, y]; r += c.red; g += c.green; bl += c.blue; n++; x += 12 }
        y += 12
    }
    if (n == 0) Color(0xFF3A3A3A) else lerp(Color((r / n).toFloat(), (g / n).toFloat(), (bl / n).toFloat()), Color.Black, 0.45f)
}.getOrDefault(Color(0xFF3A3A3A))

private fun presetLabel(name: String) = when (name) {
    "Flat" -> "Plano"; "Bass boost" -> "Más graves"; "Treble boost" -> "Más agudos"; "Vocal" -> "Voces"
    "Rock" -> "Rock"; "Pop" -> "Pop"; "Electronic" -> "Electrónica"; "Classical" -> "Clásica"; else -> name
}

@Composable
fun EqualizerDialog(app: AppState, onClose: () -> Unit) {
    val settings by app.settings.state.collectAsState()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ecualizador", Modifier.weight(1f))
            Switch(settings.eqEnabled, { on -> app.settings.update { it.copy(eqEnabled = on) }; app.player.refreshEqualizer() })
        } },
        text = {
            Column(Modifier.width(420.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Equalizer.PRESETS.keys.take(4).forEach { name ->
                        FilterChip(false, { app.settings.update { it.copy(eqGains = Equalizer.PRESETS.getValue(name).toList(), eqEnabled = true) }; app.player.refreshEqualizer() }, label = { Text(presetLabel(name), fontSize = 12.sp) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Equalizer.PRESETS.keys.drop(4).forEach { name ->
                        FilterChip(false, { app.settings.update { it.copy(eqGains = Equalizer.PRESETS.getValue(name).toList(), eqEnabled = true) }; app.player.refreshEqualizer() }, label = { Text(presetLabel(name), fontSize = 12.sp) })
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
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
    )
}

/** The full player: the cover large and blurred behind, the words beside it. */
@Composable
fun NowPlayingOverlay(app: AppState) {
    val ui by app.player.ui.collectAsState()
    val immersive = app.settings.state.collectAsState().value.immersive
    var background by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(ui.song?.cover) { background = ui.song?.cover?.let { app.images.load(it) } }
    Box(Modifier.fillMaxSize().background(Palette.Panel)) {
        val bg = background
        if (immersive && bg != null) {
            Image(bg, null, Modifier.fillMaxSize().blur(80.dp), contentScale = ContentScale.Crop, alpha = 0.55f)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        }
        Column(Modifier.fillMaxSize().padding(28.dp)) {
            Row { TextButton(onClick = { app.nowPlayingOpen = false }) { Text("⌄  Cerrar", color = Palette.Text) } }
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
        LyricsState.None -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Dim("No se encontró letra para esta canción.") }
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
                Dim("Letra · ${lyrics.provider}")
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
