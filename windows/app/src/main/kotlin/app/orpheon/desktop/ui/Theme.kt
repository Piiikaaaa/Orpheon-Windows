/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    /** The window behind the panels. */
    val Background = Color(0xFF000000)
    val Sidebar = Color(0xFF000000)
    /** The rounded panels. */
    val Panel = Color(0xFF121212)
    val Surface = Color(0xFF1A1A1A)
    val SurfaceHigh = Color(0xFF2A2A2A)
    val Hover = Color(0xFF232323)
    val Accent = Color(0xFF1ED760)
    val OnAccent = Color(0xFF000000)
    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFFB3B3B3)
    val Danger = Color(0xFFFF6B6B)
}

private val Scheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    secondary = Palette.Accent,
    background = Palette.Panel,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHigh,
    onSurfaceVariant = Palette.TextDim,
    error = Palette.Danger,
    outline = Color(0xFF4D4D4D),
)

/** Orpheon is dark: the cover and the lyrics are the light. */
@Composable
fun OrpheonTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
