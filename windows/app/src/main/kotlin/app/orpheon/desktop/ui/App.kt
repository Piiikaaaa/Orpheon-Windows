/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orpheon.desktop.AppState
import app.orpheon.desktop.Route
import kotlinx.coroutines.delay

/** The window: a top bar, three rounded panels (library, page, now playing) and the player bar, on black. */
@Composable
fun OrpheonApp(app: AppState) {
    val ui by app.player.ui.collectAsState()
    OrpheonTheme {
        Surface(Modifier.fillMaxSize(), color = Palette.Background) {
            Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TopBar(app)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Panel(Modifier.width(300.dp).fillMaxHeight()) { LibraryPanel(app) }
                        Panel(Modifier.weight(1f).fillMaxHeight(), gradient = true) {
                            when (val r = app.route) {
                                Route.Home -> HomeScreen(app)
                                Route.Search -> SearchScreen(app)
                                Route.Library -> LibraryScreen(app)
                                Route.Queue -> QueueScreen(app)
                                Route.Extensions -> ExtensionsScreen(app)
                                Route.Settings -> SettingsScreen(app)
                                is Route.Album -> AlbumScreen(app, r.uri)
                                is Route.Artist -> ArtistScreen(app, r.uri)
                                is Route.Playlist -> PlaylistScreen(app, r.id)
                            }
                            Toast(app)
                        }
                        if (app.rightPanelOpen && ui.song != null && !app.nowPlayingOpen) {
                            Panel(Modifier.width(340.dp).fillMaxHeight()) { NowPlayingPanel(app) }
                        }
                    }
                    if (app.nowPlayingOpen) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))) { NowPlayingOverlay(app) }
                }
                PlayerBar(app)
            }
        }
        ConfirmDialog(app)
        UpdateDialog(app)
    }
}

/** A rounded panel; the page's has a soft light at the top, like a cover's reflection. */
@Composable
private fun Panel(modifier: Modifier, gradient: Boolean = false, content: @Composable () -> Unit) {
    val fill = if (gradient) Modifier.background(Brush.verticalGradient(listOf(Color(0xFF2A2A2A), Palette.Panel), endY = 420f)) else Modifier.background(Palette.Panel)
    Box(modifier.clip(RoundedCornerShape(8.dp)).then(fill)) { content() }
}

@Composable
private fun TopBar(app: AppState) {
    Box(Modifier.fillMaxWidth().height(52.dp)) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Palette.Panel), contentAlignment = Alignment.Center) {
                IconBtn(Ic.BACK, { app.back() }, enabled = app.canGoBack, tint = Palette.Text, size = 18.dp)
            }
            Box(Modifier.size(34.dp).clip(CircleShape).background(Palette.Panel), contentAlignment = Alignment.Center) {
                IconBtn(Ic.FORWARD, { app.forward() }, enabled = app.canGoForward, tint = Palette.Text, size = 18.dp)
            }
        }
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(Palette.SurfaceHigh), contentAlignment = Alignment.Center) {
                IconBtn(if (app.route == Route.Home) Ic.HOME_FILLED else Ic.HOME, { app.go(Route.Home) }, tint = Palette.TextDim, size = 24.dp, active = false)
            }
            SearchBox(app)
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconBtn(Ic.PUZZLE, { app.go(Route.Extensions) }, active = app.route == Route.Extensions, size = 22.dp)
            IconBtn(Ic.GEAR, { app.go(Route.Settings) }, active = app.route == Route.Settings, size = 22.dp)
        }
    }
}

@Composable
private fun SearchBox(app: AppState) {
    Row(
        Modifier.width(440.dp).height(48.dp).clip(RoundedCornerShape(24.dp)).background(Palette.SurfaceHigh).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Ic.SEARCH, Palette.TextDim, 22.dp)
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = app.searchText,
            onValueChange = { app.searchText = it; if (app.route != Route.Search) app.go(Route.Search) },
            modifier = Modifier.weight(1f).onFocusChanged { if (it.isFocused && app.route != Route.Search) app.go(Route.Search) },
            singleLine = true,
            textStyle = TextStyle(color = Palette.Text, fontSize = 15.sp),
            cursorBrush = SolidColor(Palette.Text),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (app.searchText.isEmpty()) Text("¿Qué quieres reproducir?", color = Palette.TextDim, fontSize = 15.sp)
                    inner()
                }
            },
        )
        if (app.searchText.isNotEmpty()) IconBtn(Ic.CLOSE, { app.searchText = "" }, size = 14.dp)
    }
}

// ---- The library on the left -----------------------------------------------------------------------------

@Composable
private fun LibraryPanel(app: AppState) {
    val data by app.library.state.collectAsState()
    val local by app.local.songs.collectAsState()
    var filterKind by remember { mutableStateOf(0) }
    var text by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Tu biblioteca", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Box {
                Row(
                    Modifier.clip(RoundedCornerShape(20.dp)).background(Palette.SurfaceHigh).clickable { menu = true }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Ic.PLUS, Palette.Text, 14.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Crear", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Nueva lista") }, onClick = { menu = false; creating = true })
                    DropdownMenuItem(text = { Text("Añadir una carpeta de música") }, onClick = { menu = false; app.libraryTab = 2; app.go(Route.Library) })
                }
            }
        }
        Row(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Listas", "En este equipo").forEachIndexed { i, label ->
                val on = filterKind == i + 1
                Text(
                    label,
                    Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Palette.Text else Palette.SurfaceHigh).clickable { filterKind = if (on) 0 else i + 1 }.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = if (on) Palette.Background else Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                )
            }
        }
        Row(Modifier.padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.SEARCH, Palette.TextDim, 16.dp)
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                text, { text = it }, Modifier.weight(1f), singleLine = true,
                textStyle = TextStyle(color = Palette.Text, fontSize = 13.sp), cursorBrush = SolidColor(Palette.Text),
                decorationBox = { inner -> Box { if (text.isEmpty()) Text("Buscar en tu biblioteca", color = Palette.TextDim, fontSize = 13.sp); inner() } },
            )
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            fun shown(title: String) = text.isBlank() || title.contains(text, ignoreCase = true)
            if (filterKind != 2 && filterKind != 1 && shown("Canciones que te gustan")) item {
                LibraryItem(
                    title = "Canciones que te gustan", subtitle = "Lista · ${data.liked.size} canciones", selected = app.route == Route.Library && app.libraryTab == 0,
                    tile = { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF4500F5), Color(0xFF9A8CF5)))), contentAlignment = Alignment.Center) { Icon(Ic.HEART_FILLED, Color.White, 22.dp) } },
                ) { app.libraryTab = 0; app.go(Route.Library) }
            }
            if (filterKind != 2) items(data.playlists.filter { shown(it.name) }, key = { it.id }) { p ->
                LibraryItem(
                    title = p.name, subtitle = "Lista · ${p.songs.size} canciones", selected = (app.route as? Route.Playlist)?.id == p.id,
                    tile = { Cover(app, p.coverUrl(), 48.dp) },
                ) { app.go(Route.Playlist(p.id)) }
            }
            if (filterKind != 1 && shown("En este equipo")) item {
                LibraryItem(
                    title = "En este equipo", subtitle = "${local.size} canciones", selected = app.route == Route.Library && app.libraryTab == 2,
                    tile = { Box(Modifier.fillMaxSize().background(Palette.SurfaceHigh), contentAlignment = Alignment.Center) { Text("♫", fontSize = 22.sp, color = Palette.TextDim) } },
                ) { app.libraryTab = 2; app.go(Route.Library) }
            }
            if (filterKind == 0 && shown("Reproducido recientemente")) item {
                LibraryItem(
                    title = "Reproducido recientemente", subtitle = "${data.history.size} canciones", selected = app.route == Route.Library && app.libraryTab == 3,
                    tile = { Box(Modifier.fillMaxSize().background(Palette.SurfaceHigh), contentAlignment = Alignment.Center) { Text("↺", fontSize = 24.sp, color = Palette.TextDim) } },
                ) { app.libraryTab = 3; app.go(Route.Library) }
            }
        }
    }
    if (creating) AlertDialog(
        onDismissRequest = { creating = false },
        title = { Text("Nueva lista") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Nombre") }) },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val id = app.library.createPlaylist(name); name = ""; creating = false; app.go(Route.Playlist(id))
            }) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun LibraryItem(title: String, subtitle: String, selected: Boolean, tile: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().rowHover(selected = selected).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(4.dp))) { tile() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (selected) Palette.Accent else Palette.Text)
            Dim(subtitle)
        }
    }
}

/** A short message over the content, for a few seconds. */
@Composable
private fun Toast(app: AppState) {
    val message = app.toast ?: return
    LaunchedEffect(message) { delay(3_500); if (app.toast == message) app.toast = null }
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.BottomCenter) {
        Text(
            message,
            Modifier.clip(RoundedCornerShape(10.dp)).background(Palette.SurfaceHigh).clickable { app.toast = null }.padding(horizontal = 18.dp, vertical = 12.dp),
            fontSize = 14.sp,
        )
    }
}

/** An extension asks the user something. */
@Composable
private fun ConfirmDialog(app: AppState) {
    val request by app.extensions.confirm.collectAsState()
    val r = request ?: return
    AlertDialog(
        onDismissRequest = { app.extensions.answerConfirm(false) },
        title = { Text(app.extensions.installed.value.firstOrNull { it.manifest.id == r.extensionId }?.manifest?.name ?: r.extensionId) },
        text = { Text(r.text) },
        confirmButton = { TextButton(onClick = { app.extensions.answerConfirm(true) }) { Text("Permitir") } },
        dismissButton = { TextButton(onClick = { app.extensions.answerConfirm(false) }) { Text("No") } },
    )
}

/** A new version was found: read what is new, install now or later. */
@Composable
private fun UpdateDialog(app: AppState) {
    val u = app.updater.available ?: return
    if (!app.updater.prompt) return
    val ready = app.updater.downloaded != null
    AlertDialog(
        onDismissRequest = { app.updater.prompt = false },
        title = { Text("Orpheon ${u.version} ya está disponible") },
        text = {
            Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (ready) "La actualización está descargada. Orpheon se cerrará, la instalará y se abrirá de nuevo." else app.updater.status.ifBlank { "Descargando…" }, fontSize = 14.sp)
                if (u.notes.isNotBlank()) Text(u.notes.take(600), fontSize = 13.sp, color = Palette.TextDim)
            }
        },
        confirmButton = { TextButton(onClick = { app.updater.prompt = false; app.updater.installNow() }, enabled = ready || u.msiUrl == null) { Text(if (ready) "Instalar y reiniciar" else "Abrir la página de la versión") } },
        dismissButton = { TextButton(onClick = { app.updater.prompt = false }) { Text("Más tarde") } },
    )
}
