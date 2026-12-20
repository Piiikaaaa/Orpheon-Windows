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
    "ytmusic" to "YouTube Music (solo metadatos)",
    "tidal" to "TIDAL (solo metadatos)",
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
        Title("Ajustes")

        SectionTitle("Aspecto y ventana")
        SwitchRow("Reproductor inmersivo", "La portada, desenfocada, detrás del reproductor completo, con la letra al lado.", s.immersive) { v -> app.settings.update { it.copy(immersive = v) } }
        SwitchRow("Seguir sonando en la bandeja", "Al cerrar la ventana se oculta junto al reloj; usa el menú de la bandeja para salir.", s.closeToTray) { v -> app.settings.update { it.copy(closeToTray = v) } }

        SectionTitle("Sonido")
        OutlinedButton(onClick = { eq = true }) { Text("🎚  Ecualizador" + if (s.eqEnabled) " (activado)" else "") }

        SectionTitle("Dónde se buscan las canciones")
        Dim("Catálogos públicos, en el orden en que se consultan. Nombran las canciones; no las reproducen.", maxLines = 2)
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
            label = { Text("País (2 letras)") }, singleLine = true, modifier = Modifier.width(220.dp).padding(top = 8.dp),
        )

        SectionTitle("Actualizaciones")
        SwitchRow("Actualizar automáticamente", "Busca una versión nueva al abrir Orpheon (y cada pocas horas), la descarga en segundo plano y pregunta antes de instalar.", s.autoUpdate) { v -> app.settings.update { it.copy(autoUpdate = v) } }
        SwitchRow("Actualizar las extensiones automáticamente", "Las extensiones instaladas se actualizan en segundo plano. Una que pida más que antes (un permiso o una dirección nuevos) espera tu revisión en la Tienda.", s.autoUpdateExtensions) { v -> app.settings.update { it.copy(autoUpdateExtensions = v) } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { app.updater.check(manual = true) }, enabled = !app.updater.checking) { Text("Buscar ahora") }
            if (app.updater.downloaded != null) Button(onClick = { app.updater.installNow() }) { Text("Instalar ${app.updater.available?.version} y reiniciar") }
        }
        if (app.updater.status.isNotBlank()) Dim(app.updater.status, maxLines = 2)

        SectionTitle("Acerca de")
        Text("Orpheon para Windows ${APP_VERSION}", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Dim("Una versión de escritorio de Orpheon, de kota-zo. Software libre bajo la GNU GPL versión 3: puedes usarlo, estudiarlo, cambiarlo y compartirlo, y el código de cualquier versión que compartas debe seguir disponible bajo la misma licencia.", maxLines = 5)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { openLink("https://github.com/kota-zo/Orpheon") }) { Text("Orpheon en GitHub") }
            TextButton(onClick = { openLink("https://www.gnu.org/licenses/gpl-3.0.html") }) { Text("GPL-3.0") }
            TextButton(onClick = { openLink("https://github.com/kushagrasinghx/BitChord") }) { Text("BitChord (aspecto inmersivo)") }
        }
        Dim("Decodificación de audio con FFmpeg a través de JavaCV (LGPL/GPL). Letras de LRCLIB. Las portadas y los metadatos vienen de los catálogos públicos de arriba.", maxLines = 3)
        Dim("Tus datos están en: ${app.dataFolder()}", maxLines = 2)
        Spacer(Modifier.height(32.dp))
    }
    if (eq) EqualizerDialog(app) { eq = false }
}
