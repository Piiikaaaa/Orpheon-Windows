/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.orpheon.desktop.core.Catalogs
import app.orpheon.desktop.core.ImageLoader
import app.orpheon.desktop.core.LyricsService
import app.orpheon.desktop.core.PlayerController
import app.orpheon.desktop.data.AppDirs
import app.orpheon.desktop.data.JsonFile
import app.orpheon.desktop.data.Library
import app.orpheon.desktop.data.LibraryData
import app.orpheon.desktop.data.LocalLibrary
import app.orpheon.desktop.data.Settings
import app.orpheon.desktop.data.SettingsStore
import app.orpheon.desktop.ext.ExtensionManager
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

sealed interface Route {
    data object Home : Route
    data object Search : Route
    data object Library : Route
    data object Queue : Route
    data object Extensions : Route
    data object Settings : Route
    data class Album(val uri: String) : Route
    data class Artist(val uri: String) : Route
    data class Playlist(val id: String) : Route
}

/** Everything the window shares: the services, the navigation, a message to show. */
class AppState {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val settings = SettingsStore(JsonFile(File(AppDirs.root, "settings.json"), Settings.serializer()) { Settings() })
    val library = Library(JsonFile(File(AppDirs.root, "library.json"), LibraryData.serializer()) { LibraryData() })
    val local = LocalLibrary()
    val images = ImageLoader(http)
    val extensions = ExtensionManager(http, scope) { settings.state.value.sourceOrder }
    val catalogs = Catalogs(http) { settings.state.value }
    private val lyrics = LyricsService(extensions, http)
    val player = PlayerController(scope, settings, library, extensions, catalogs, lyrics)
    init {
        scope.launch {
            delay(15_000)
            while (true) {
                if (settings.state.value.autoUpdateExtensions) {
                    runCatching { extensions.autoUpdate() }.getOrNull()?.let { r ->
                        if (r.updated.isNotEmpty()) toast = "Extensiones actualizadas: ${r.updated.joinToString()}"
                        else if (r.needsReview.isNotEmpty()) toast = "Una actualización de extensión necesita tu revisión: ${r.needsReview.joinToString()} (Extensiones → Tienda)"
                    }
                }
                delay(6 * 3600 * 1000L)
            }
        }
    }
    val updater = Updater(http, scope, { settings.state.value.autoUpdate }, { shutdown() })

    // ---- navigation ----------------------------------------------------------------------------------------

    var stack by mutableStateOf<List<Route>>(listOf(Route.Home))
        private set

    val route: Route get() = stack.last()

    /** Pages the user went back from, so the forward arrow can return to them. */
    var forwardStack by mutableStateOf<List<Route>>(emptyList())
        private set

    /** Top-level places replace the whole stack; pages (an album, an artist) are added to it. */
    fun go(r: Route) {
        if (r == route && (r !is Route.Album && r !is Route.Artist && r !is Route.Playlist)) { nowPlayingOpen = false; return }
        stack = if (r is Route.Album || r is Route.Artist || r is Route.Playlist) stack + r else listOf(r)
        forwardStack = emptyList()
        nowPlayingOpen = false
    }

    fun back() { if (stack.size > 1) { forwardStack = forwardStack + stack.last(); stack = stack.dropLast(1) } }

    fun forward() { if (forwardStack.isNotEmpty()) { stack = stack + forwardStack.last(); forwardStack = forwardStack.dropLast(1) } }

    val canGoBack: Boolean get() = stack.size > 1

    val canGoForward: Boolean get() = forwardStack.isNotEmpty()

    /** The text of the search box in the top bar (the Search page shows its results). */
    var searchText by mutableStateOf("")

    /** The right-hand "Now playing" panel. */
    var rightPanelOpen by mutableStateOf(true)

    /** Which list the Library page opens on (0 liked, 1 playlists, 2 this computer, 3 history). */
    var libraryTab by mutableStateOf(0)

    var nowPlayingOpen by mutableStateOf(false)

    /** A short message at the bottom of the window. */
    var toast by mutableStateOf<String?>(null)

    fun say(message: String) { toast = message }

    init {
        // The folders of music are read again at each start.
        scope.launch { local.scan(settings.state.value.localFolders) }
    }

    fun shutdown() {
        player.shutdown()
        scope.cancel()
    }
}

/** Where this computer's copy of the app's files are (shown in Settings). */
fun AppState.dataFolder(): String = AppDirs.root.absolutePath
