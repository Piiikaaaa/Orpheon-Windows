/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orpheon.desktop.APP_VERSION
import app.orpheon.desktop.AppState
import app.orpheon.desktop.dataFolder

private val PROVIDER_NAMES = mapOf(
    "deezer" to "Deezer",
    "ytmusic" to "YouTube Music (metadata only)",
    "tidal" to "TIDAL (metadata only)",
    "itunes" to "iTunes / Apple Music",
    "musicbrainz" to "MusicBrainz",
)

private fun openLink(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}

@Composable
private fun SwitchRow(label: String, description: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(label); Dim(description, maxLines = 2) }
        Switch(value, onChange)
    }
}

@Composable
fun SettingsScreen(app: AppState) {
    val s by app.settings.state.collectAsState()
    var eq by remember { mutableStateOf(false) }
    // Providers on, in order; the ones off are listed after them.
    val all = PROVIDER_NAMES.keys.toList()
    val off = all.filter { it !in s.providerOrder }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp)) {
        Spacer(Modifier.height(24.dp))
        Title("Settings")

        SectionTitle("Appearance and window")
        SwitchRow("Immersive player", "The cover, blurred, behind the full player, with the lyrics beside it.", s.immersive) { v -> app.settings.update { it.copy(immersive = v) } }
        SwitchRow("Keep playing in the tray", "Closing the window hides it next to the clock; use the tray menu to quit.", s.closeToTray) { v -> app.settings.update { it.copy(closeToTray = v) } }

        SectionTitle("Sound")
        OutlinedButton(onClick = { eq = true }) { Text("🎚  Equalizer" + if (s.eqEnabled) " (on)" else "") }

        SectionTitle("Where songs are searched")
        Dim("Public catalogues, in the order they are asked. They name the songs; they do not play them.", maxLines = 2)
        s.providerOrder.forEachIndexed { i, id ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(true, { app.settings.update { st -> st.copy(providerOrder = st.providerOrder - id) } }, enabled = s.providerOrder.size > 1)
                Text(PROVIDER_NAMES[id] ?: id, Modifier.weight(1f))
                TextButton(onClick = { app.settings.update { st -> st.copy(providerOrder = st.providerOrder.toMutableList().also { l -> l.add(i - 1, l.removeAt(i)) }) } }, enabled = i > 0) { Text("↑") }
                TextButton(onClick = { app.settings.update { st -> st.copy(providerOrder = st.providerOrder.toMutableList().also { l -> l.add(i + 1, l.removeAt(i)) }) } }, enabled = i < s.providerOrder.lastIndex) { Text("↓") }
            }
        }
        off.forEach { id ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(false, { app.settings.update { st -> st.copy(providerOrder = st.providerOrder + id) } })
                Text(PROVIDER_NAMES[id] ?: id, color = Palette.TextDim)
            }
        }
        OutlinedTextField(
            s.countryCode, { v -> app.settings.update { it.copy(countryCode = v.uppercase().take(2)) } },
            label = { Text("Country (2 letters)") }, singleLine = true, modifier = Modifier.width(220.dp).padding(top = 8.dp),
        )

        SectionTitle("Updates")
        SwitchRow("Update automatically", "Looks for a new version when Orpheon starts (and every few hours), downloads it in the background and asks before installing.", s.autoUpdate) { v -> app.settings.update { it.copy(autoUpdate = v) } }
        SwitchRow("Update extensions automatically", "Installed extensions are updated in the background. One that asks for more than before (a new permission or address) waits for your review in the Store.", s.autoUpdateExtensions) { v -> app.settings.update { it.copy(autoUpdateExtensions = v) } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { app.updater.check(manual = true) }, enabled = !app.updater.checking) { Text("Check now") }
            if (app.updater.downloaded != null) Button(onClick = { app.updater.installNow() }) { Text("Install ${app.updater.available?.version} and restart") }
        }
        if (app.updater.status.isNotBlank()) Dim(app.updater.status, maxLines = 2)

        SectionTitle("About")
        Text("Orpheon for Windows ${APP_VERSION}", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Dim("A desktop port of Orpheon by kota-zo. Free software under the GNU GPL version 3: you may use, study, change and share it, and the source of any version you share must stay available under the same licence.", maxLines = 5)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { openLink("https://github.com/kota-zo/Orpheon") }) { Text("Orpheon on GitHub") }
            TextButton(onClick = { openLink("https://www.gnu.org/licenses/gpl-3.0.html") }) { Text("GPL-3.0") }
            TextButton(onClick = { openLink("https://github.com/kushagrasinghx/BitChord") }) { Text("BitChord (Immersive look)") }
        }
        Dim("Audio decoding by FFmpeg through JavaCV (LGPL/GPL). Lyrics by LRCLIB. Covers and metadata come from the public catalogues above.", maxLines = 3)
        Dim("Your data lives in: ${app.dataFolder()}", maxLines = 2)
        Spacer(Modifier.height(32.dp))
    }
    if (eq) EqualizerDialog(app) { eq = false }
}
