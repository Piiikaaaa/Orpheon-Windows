/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val Background = Color(0xFF0E0E13)
    val Sidebar = Color(0xFF0A0A0E)
    val Surface = Color(0xFF16161D)
    val SurfaceHigh = Color(0xFF20202A)
    val Accent = Color(0xFF8B7CFF)
    val OnAccent = Color(0xFF0E0A24)
    val Text = Color(0xFFF2F2F7)
    val TextDim = Color(0xFFA6A6B5)
    val Danger = Color(0xFFFF6B6B)
}

private val Scheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    secondary = Palette.Accent,
    background = Palette.Background,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHigh,
    onSurfaceVariant = Palette.TextDim,
    error = Palette.Danger,
    outline = Color(0xFF3A3A48),
)

/** Orpheon is dark: the cover and the lyrics are the light. */
@Composable
fun OrpheonTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
