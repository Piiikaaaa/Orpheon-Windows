/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.extensions.Catalog
import app.myspoti.extensions.ExtensionPackage
import app.myspoti.extensions.Manifest
import app.myspoti.extensions.Setting
import app.orpheon.desktop.APP_VERSION
import app.orpheon.desktop.AppState
import app.orpheon.desktop.ext.InstalledExtension
import app.orpheon.desktop.ext.jsonOf
import app.orpheon.desktop.ext.textOf
import kotlinx.coroutines.launch

@Composable
fun ExtensionsScreen(app: AppState) {
    var tab by remember { mutableStateOf(0) }
    // What is about to be installed: shown to the user (what it asks) before anything is written.
    var pending by remember { mutableStateOf<Pair<ByteArray, ExtensionPackage>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun prepare(load: suspend () -> ByteArray) {
        busy = true
        scope.launch {
            try {
                val zip = load()
                pending = zip to app.extensions.preview(zip)
            } catch (e: Throwable) {
                app.say("No se instaló: ${e.message}")
            } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        Spacer(Modifier.height(24.dp))
        Title("Extensiones")
        Dim("Las extensiones dan a Orpheon su sonido y más: fuentes de audio, letras, scrobbling. Las eliges tú y cada una muestra lo que pide antes de instalarse.", maxLines = 3)
        TabRow(tab, Modifier.padding(top = 12.dp), containerColor = androidx.compose.ui.graphics.Color.Transparent) {
            listOf("Instaladas", "Tienda", "Instalar desde…").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        when (tab) {
            0 -> InstalledTab(app)
            1 -> StoreTab(app, busy) { index, entry -> prepare { app.extensions.fetchEntry(index, entry) } }
            else -> InstallFromTab(app, busy) { load -> prepare(load) }
        }
    }

    pending?.let { (zip, pkg) ->
        InstallDialog(pkg.manifest, onCancel = { pending = null }, onInstall = {
            pending = null
            scope.launch {
                try {
                    val done = app.extensions.install(zip)
                    app.say("${done.manifest.name} instalada")
                    tab = 0
                } catch (e: Throwable) { app.say("No se instaló: ${e.message}") }
            }
        })
    }
}

/** What the extension asks, in plain words, and the choice. */
@Composable
private fun InstallDialog(m: Manifest, onCancel: () -> Unit, onInstall: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("¿Instalar ${m.name}?") },
        text = {
            Column(Modifier.width(460.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Dim("${m.name} ${m.version} · de ${m.author}")
                if (m.description.isNotBlank()) Text(m.description, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text("Pide permiso para:", fontWeight = FontWeight.SemiBold)
                val asks = m.declared()
                if (asks.isEmpty()) Dim("Nada.")
                asks.forEach { a ->
                    Column {
                        Text("• ${a.name}${if (a.hosts.isNotEmpty()) "  (${a.hosts.joinToString(", ")})" else ""}", fontSize = 14.sp)
                        if (a.why.isNotBlank()) Dim("   ${a.why}", maxLines = 2)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Dim("Instala solo extensiones de autores en los que confíes.", maxLines = 2)
            }
        },
        confirmButton = { Button(onClick = onInstall) { Text("Instalar") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancelar") } },
    )
}

@Composable
private fun InstalledTab(app: AppState) {
    val installed by app.extensions.installed.collectAsState()
    val settings by app.settings.state.collectAsState()
    if (installed.isEmpty()) { Empty("No hay ninguna extensión instalada. Abre «Tienda» para ver la lista oficial."); return }
    // The order in which audio sources and lyrics extensions are asked.
    val order = (settings.sourceOrder.filter { id -> installed.any { it.manifest.id == id } } + installed.map { it.manifest.id }.filter { it !in settings.sourceOrder })
    val sorted = order.mapNotNull { id -> installed.firstOrNull { it.manifest.id == id } }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 14.dp)) {
        items(sorted, key = { it.manifest.id }) { ext ->
            ExtensionCard(app, ext, position = sorted.indexOf(ext), count = sorted.size) { move ->
                val list = sorted.map { it.manifest.id }.toMutableList()
                val at = list.indexOf(ext.manifest.id)
                val to = (at + move).coerceIn(0, list.lastIndex)
                list.add(to, list.removeAt(at))
                app.settings.update { it.copy(sourceOrder = list) }
            }
        }
    }
}

@Composable
private fun ExtensionCard(app: AppState, ext: InstalledExtension, position: Int, count: Int, move: (Int) -> Unit) {
    val m = ext.manifest
    var open by remember { mutableStateOf(false) }
    var logOpen by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val logs by app.extensions.logs.collectAsState()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Surface).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(Palette.SurfaceHigh), contentAlignment = Alignment.Center) {
                Text(m.name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = Palette.Accent)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, fontWeight = FontWeight.SemiBold)
                Dim("${m.version} · ${m.author}" + listOfNotNull(if (ext.providesAudio) "audio" else null, if (ext.providesLyrics) "letras" else null).let { if (it.isEmpty()) "" else " · " + it.joinToString(", ") })
            }
            Switch(ext.enabled, { app.extensions.setEnabled(m.id, it) })
        }
        if (m.description.isNotBlank()) Dim(m.description, Modifier.padding(top = 8.dp), maxLines = 3)
        ext.error?.let { Text(it, color = Palette.Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (m.settings.isNotEmpty()) TextButton(onClick = { open = !open }) { Text(if (open) "Ocultar ajustes" else "Ajustes") }
            TextButton(onClick = { logOpen = true }) { Text("Registro") }
            if (ext.providesAudio || ext.providesLyrics) {
                TextButton(onClick = { move(-1) }, enabled = position > 0) { Text("↑ Consultar antes") }
                TextButton(onClick = { move(1) }, enabled = position < count - 1) { Text("↓ Consultar después") }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { confirmRemove = true }) { Text("Quitar", color = Palette.Danger) }
        }
        if (open) {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                m.settings.filter { it.type != "unknown" }.forEach { SettingField(app, m.id, it) }
            }
        }
    }
    if (logOpen) AlertDialog(
        onDismissRequest = { logOpen = false },
        title = { Text("${m.name}: registro") },
        text = { Box(Modifier.width(560.dp).height(280.dp)) { LazyColumn { items(logs[m.id].orEmpty().asReversed()) { Text(it, fontSize = 12.sp) } } } },
        confirmButton = { TextButton(onClick = { logOpen = false }) { Text("Cerrar") } },
        dismissButton = { TextButton(onClick = { app.extensions.clearLog(m.id) }) { Text("Borrar") } },
    )
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("¿Quitar ${m.name}?") },
        text = { Text("Sus ajustes y datos también se borran.") },
        confirmButton = { TextButton(onClick = { app.extensions.uninstall(m.id); confirmRemove = false }) { Text("Quitar") } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun SettingField(app: AppState, id: String, s: Setting) {
    val stored = app.extensions.settingValue(id, s.key)
    var text by remember(id, s.key) { mutableStateOf(textOf(stored ?: s.default?.toString())) }
    Column {
        when (s.type) {
            "toggle" -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.label, Modifier.weight(1f))
                Switch(text.equals("true", true), { text = it.toString(); app.extensions.setSetting(id, s.key, jsonOf("toggle", text)) })
            }
            "button" -> OutlinedButton(onClick = { app.extensions.pressButton(id, s.key) }) { Text(s.label) }
            "choice" -> {
                var menu by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { menu = true }) { Text("${s.label}: ${s.optionLabel(text.ifBlank { s.options.firstOrNull().orEmpty() })}") }
                    DropdownMenu(menu, { menu = false }) {
                        s.options.forEach { o ->
                            DropdownMenuItem(text = { Text(s.optionLabel(o)) }, onClick = { text = o; app.extensions.setSetting(id, s.key, jsonOf("choice", o)); menu = false })
                        }
                    }
                }
            }
            else -> OutlinedTextField(
                text, { text = it; app.extensions.setSetting(id, s.key, if (it.isBlank()) null else jsonOf(s.type, it)) },
                label = { Text(s.label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = if (s.type == "secret") PasswordVisualTransformation() else VisualTransformation.None,
            )
        }
        if (s.description.isNotBlank()) Dim(s.description, maxLines = 2)
    }
}

@Composable
private fun StoreTab(app: AppState, busy: Boolean, onInstall: (Catalog, Catalog.Entry) -> Unit) {
    var reload by remember { mutableStateOf(0) }
    var filter by remember { mutableStateOf("") }
    val installed by app.extensions.installed.collectAsState()
    val state = rememberLoad(reload) { app.extensions.storeIndex() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(filter, { filter = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Filtrar") })
            OutlinedButton(onClick = { reload++ }) { Text("Actualizar lista") }
        }
        LoadView(state) { index ->
            val shown = index.extensions.filter { it.compatible(APP_VERSION) }.filter {
                filter.isBlank() || (it.name + it.description + it.tags.joinToString(" ")).contains(filter, ignoreCase = true)
            }
            if (shown.isEmpty()) Empty(if (filter.isBlank()) "Aún no se han encontrado extensiones. La tienda lee la lista oficial y los repositorios con la etiqueta «myspoti-extension» en GitHub, GitLab y Codeberg. Prueba «Actualizar lista»." else "No se encontró nada.")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(shown, key = { it.id }) { e ->
                    val have = installed.firstOrNull { it.manifest.id == e.id }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Surface).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name, fontWeight = FontWeight.SemiBold)
                            Dim("${e.version} · ${e.author}")
                            if (e.description.isNotBlank()) Dim(e.description, maxLines = 2)
                        }
                        Spacer(Modifier.width(12.dp))
                        val upToDate = have != null && have.manifest.versionCode >= e.versionCode
                        Button(onClick = { onInstall(index, e) }, enabled = !busy && !upToDate) {
                            Text(if (have == null) "Instalar" else if (upToDate) "Instalada" else "Actualizar")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstallFromTab(app: AppState, busy: Boolean, prepare: (suspend () -> ByteArray) -> Unit) {
    var source by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Desde un repositorio o una dirección .zip", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            source, { source = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("propietario/nombre, https://github.com/propietario/nombre o https://…/extension.zip") },
        )
        Button(onClick = { prepare { app.extensions.fetchPackage(source) } }, enabled = source.isNotBlank() && !busy) { Text("Revisarla") }
        Spacer(Modifier.height(10.dp))
        Text("Desde un archivo", fontWeight = FontWeight.SemiBold)
        OutlinedButton(onClick = { prepare { chooseFile("Elige un paquete de extensión", "zip")?.readBytes() ?: error("no se eligió ningún archivo") } }, enabled = !busy) { Text("Elegir un .zip…") }
        Dim("No se instala nada hasta que hayas visto lo que pide la extensión.")
    }
}


