/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.myspoti.extensions.AppVersion
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

private class NoReleases : Exception("no release published")

/** A newer version of the app, found on the releases page. */
data class AppUpdate(val version: String, val notes: String, val page: String, val msiUrl: String?, val sha256: String?)

/**
 * Keeps the app up to date from its GitHub releases (tags `windows-vX.Y.Z`): looks when the app starts and every 6
 * hours, downloads the installer in the background and, when the user agrees, closes the app, installs and reopens it.
 */
class Updater(private val http: OkHttpClient, private val scope: CoroutineScope, private val enabled: () -> Boolean, private val shutdown: () -> Unit) {
    companion object {
        const val REPO = "Piiikaaaa/Orpheon-Windows"
        const val LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    }

    /** The update found (null: none), what is happening with it, and a file once it has been downloaded. */
    var available by mutableStateOf<AppUpdate?>(null); private set
    var downloaded by mutableStateOf<File?>(null); private set
    var status by mutableStateOf(""); private set
    var checking by mutableStateOf(false); private set
    /** Whether the "update available" window is open (closed with Later; opens again on the next check). */
    var prompt by mutableStateOf(false)

    fun start() {
        scope.launch {
            delay(5_000)
            while (true) {
                if (enabled()) check(manual = false)
                delay(6 * 3600 * 1000L)
            }
        }
    }

    fun check(manual: Boolean) {
        if (checking) return
        checking = true
        if (manual) status = "Buscando actualizaciones…"
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) { fetch() }
                if (found != null && AppVersion.compare(found.version, APP_VERSION) > 0) {
                    if (available?.version != found.version) downloaded = null
                    available = found
                    status = "La versión ${found.version} está disponible."
                    prompt = true
                    if (found.msiUrl != null && downloaded == null) download(found)
                } else {
                    available = null
                    if (manual) status = "Tienes la última versión ($APP_VERSION)."
                }
            } catch (e: NoReleases) {
                available = null
                if (manual) status = "Aún no hay ninguna versión publicada: tienes la última ($APP_VERSION)."
            } catch (e: Throwable) {
                if (manual) status = "No se pudo buscar actualizaciones: ${e.message}"
            } finally { checking = false }
        }
    }

    private fun get(url: String): okhttp3.Response {
        val r = http.newCall(Request.Builder().url(url).header("User-Agent", "Orpheon-Desktop").header("Accept", "application/vnd.github+json").build()).execute()
        if (r.code == 404 && url == LATEST) { r.close(); throw NoReleases() }
        if (!r.isSuccessful) { r.close(); throw IllegalStateException("HTTP ${r.code}") }
        return r
    }

    private fun fetch(): AppUpdate? {
        val text = get(LATEST).use { it.body.string() }
        val o = Json.parseToJsonElement(text).jsonObject
        val tag = o["tag_name"]?.jsonPrimitive?.content ?: return null
        val version = tag.removePrefix("windows-").removePrefix("v")
        val assets = (o["assets"] as? JsonArray).orEmpty().map { it.jsonObject }
        val msi = assets.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".msi", true) == true }
        return AppUpdate(
            version = version,
            notes = o["body"]?.jsonPrimitive?.content.orEmpty(),
            page = o["html_url"]?.jsonPrimitive?.content ?: "https://github.com/$REPO/releases",
            msiUrl = msi?.get("browser_download_url")?.jsonPrimitive?.content,
            sha256 = msi?.get("digest")?.jsonPrimitive?.content?.removePrefix("sha256:"),
        )
    }

    private suspend fun download(u: AppUpdate) {
        status = "Descargando la versión ${u.version}…"
        try {
            val file = withContext(Dispatchers.IO) {
                val dir = File(System.getProperty("java.io.tmpdir"), "orpheon-update").also { it.mkdirs() }
                val out = File(dir, "Orpheon-${u.version}.msi")
                get(u.msiUrl!!).use { r -> r.body.byteStream().use { i -> out.outputStream().use { o -> i.copyTo(o) } } }
                u.sha256?.takeIf { it.isNotBlank() }?.let { want ->
                    val md = MessageDigest.getInstance("SHA-256")
                    out.inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
                    val got = md.digest().joinToString("") { "%02x".format(it) }
                    if (!got.equals(want, true)) { out.delete(); throw IllegalStateException("la descarga no coincide con su suma de comprobación") }
                }
                out
            }
            downloaded = file
            status = "La versión ${u.version} está lista para instalar."
        } catch (e: Throwable) { status = "Falló la descarga: ${e.message}" }
    }

    /** Whether this copy was installed by the installer (so the .msi can replace it), not unzipped (portable). */
    private fun installed(): Boolean {
        val exe = System.getProperty("jpackage.app-path") ?: return false
        val roots = listOfNotNull(System.getenv("LOCALAPPDATA"), System.getenv("ProgramFiles"))
        return roots.any { exe.startsWith(it, ignoreCase = true) }
    }

    /** Closes the app, installs the downloaded version and opens it again. Portable copies get the release page. */
    fun installNow() {
        val file = downloaded
        val exe = System.getProperty("jpackage.app-path")
        if (file == null || !installed() || exe == null) {
            runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(available?.page ?: "https://github.com/$REPO/releases")) }
            return
        }
        val bat = File(file.parentFile, "update.bat")
        bat.writeText(
            "@echo off\r\nping -n 3 127.0.0.1 >nul\r\nmsiexec /i \"${file.absolutePath}\" /passive /norestart\r\nstart \"\" \"$exe\"\r\n",
        )
        ProcessBuilder("cmd", "/c", "start", "", "/min", bat.absolutePath).start()
        shutdown()
        kotlin.system.exitProcess(0)
    }
}
