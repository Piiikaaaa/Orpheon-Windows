/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import app.orpheon.desktop.ui.OrpheonApp

fun main() {
    val app = AppState()
    app.updater.start()
    application {
        var visible by remember { mutableStateOf(true) }
        val settings by app.settings.state.collectAsState()
        val ui by app.player.ui.collectAsState()
        val icon = remember { BitmapPainter(useResource("icon.png") { loadImageBitmap(it) }) }
        val windowState = rememberWindowState(size = DpSize(1280.dp, 820.dp))
        val trayState = rememberTrayState()

        fun quit() {
            app.shutdown()
            exitApplication()
        }

        Tray(
            icon = icon,
            state = trayState,
            tooltip = ui.song?.let { "${it.title} · ${it.artist}" } ?: "Orpheon",
            onAction = { visible = true },
            menu = {
                Item("Abrir Orpheon", onClick = { visible = true })
                Item(if (ui.playing) "Pausa" else "Reproducir", onClick = { app.player.toggle() })
                Item("Siguiente", onClick = { app.player.next() })
                Item("Anterior", onClick = { app.player.previous() })
                Separator()
                Item("Salir", onClick = ::quit)
            },
        )

        Window(
            onCloseRequest = { if (settings.closeToTray) visible = false else quit() },
            visible = visible,
            state = windowState,
            title = ui.song?.let { "${it.title} · ${it.artist}" } ?: "Orpheon",
            icon = icon,
            onPreviewKeyEvent = { e ->
                // Media keys, and Ctrl+arrows: they never fight a text field for the key.
                if (e.type != KeyEventType.KeyDown) return@Window false
                when {
                    e.key == Key.MediaPlayPause -> { app.player.toggle(); true }
                    e.key == Key.MediaNext -> { app.player.next(); true }
                    e.key == Key.MediaPrevious -> { app.player.previous(); true }
                    e.isCtrlPressed && e.key == Key.DirectionRight -> { app.player.next(); true }
                    e.isCtrlPressed && e.key == Key.DirectionLeft -> { app.player.previous(); true }
                    e.isCtrlPressed && e.key == Key.P -> { app.player.toggle(); true }
                    else -> false
                }
            },
        ) {
            OrpheonApp(app)
        }
    }
}
