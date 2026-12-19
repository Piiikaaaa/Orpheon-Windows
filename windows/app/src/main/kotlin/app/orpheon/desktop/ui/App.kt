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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orpheon.desktop.AppState
import app.orpheon.desktop.Route
import kotlinx.coroutines.delay

private data class NavItem(val label: String, val glyph: String, val route: Route)

private val NAV = listOf(
    NavItem("Home", "⌂", Route.Home),
    NavItem("Search", "⌕", Route.Search),
    NavItem("Library", "♫", Route.Library),
    NavItem("Queue", "☰", Route.Queue),
    NavItem("Extensions", "✚", Route.Extensions),
    NavItem("Settings", "⚙", Route.Settings),
)

@Composable
fun OrpheonApp(app: AppState) {
    OrpheonTheme {
        Surface(Modifier.fillMaxSize(), color = Palette.Background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Sidebar(app)
                    Box(Modifier.weight(1f).fillMaxHeight()) {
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
                        if (app.nowPlayingOpen) NowPlayingOverlay(app)
                        Toast(app)
                    }
                }
                PlayerBar(app)
            }
        }
        ConfirmDialog(app)
        UpdateDialog(app)
    }
}

@Composable
private fun Sidebar(app: AppState) {
    val logo = androidx.compose.runtime.remember { runCatching { useResource("icon.png") { loadImageBitmap(it) } }.getOrNull() }
    Column(Modifier.width(210.dp).fillMaxHeight().background(Palette.Sidebar).padding(12.dp)) {
        Row(Modifier.padding(8.dp, 12.dp, 8.dp, 20.dp), verticalAlignment = Alignment.CenterVertically) {
            logo?.let { Image(it, null, Modifier.width(30.dp).height(30.dp).clip(RoundedCornerShape(7.dp))) }
            Spacer(Modifier.width(10.dp))
            Text("Orpheon", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        NAV.forEach { item ->
            val selected = app.route == item.route || (item.route == Route.Library && app.route is Route.Playlist)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (selected) Palette.SurfaceHigh else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { app.go(item.route) }.padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(item.glyph, Modifier.width(28.dp), color = if (selected) Palette.Accent else Palette.TextDim, fontSize = 17.sp)
                Text(item.label, color = if (selected) Palette.Text else Palette.TextDim, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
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
        confirmButton = { TextButton(onClick = { app.extensions.answerConfirm(true) }) { Text("Allow") } },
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
        title = { Text("Orpheon ${u.version} is available") },
        text = {
            Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (ready) "The update is downloaded. Orpheon will close, install it and open again." else app.updater.status.ifBlank { "Downloading…" }, fontSize = 14.sp)
                if (u.notes.isNotBlank()) Text(u.notes.take(600), fontSize = 13.sp, color = Palette.TextDim)
            }
        },
        confirmButton = { TextButton(onClick = { app.updater.prompt = false; app.updater.installNow() }, enabled = ready || u.msiUrl == null) { Text(if (ready) "Install and restart" else "Open release page") } },
        dismissButton = { TextButton(onClick = { app.updater.prompt = false }) { Text("Later") } },
    )
}
