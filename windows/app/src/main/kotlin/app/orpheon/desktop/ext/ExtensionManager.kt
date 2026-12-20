/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.ext

import app.myspoti.extensions.Archive
import app.myspoti.extensions.AudioQuery
import app.myspoti.extensions.AudioStream
import app.myspoti.extensions.BlockList
import app.myspoti.extensions.Catalog
import app.myspoti.extensions.CodeHost
import app.myspoti.extensions.Discovery
import app.myspoti.extensions.GitHub
import app.myspoti.extensions.ExtensionException
import app.myspoti.extensions.ExtensionPackage
import app.myspoti.extensions.ExtensionRuntime
import app.myspoti.extensions.GitHubRepo
import app.myspoti.extensions.Hook
import app.myspoti.extensions.HookBudgets
import app.myspoti.extensions.Host
import app.myspoti.extensions.LyricsResult
import app.myspoti.extensions.Manifest
import app.myspoti.extensions.Storage
import app.orpheon.desktop.APP_VERSION
import app.orpheon.desktop.core.Song
import app.orpheon.desktop.data.AppDirs
import app.orpheon.desktop.data.AppJson
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request

/** An extension asking the user to allow something ("delete this playlist?"): the window shows it and answers. */
class ConfirmRequest(val extensionId: String, val text: String, val answer: CompletableDeferred<Boolean> = CompletableDeferred())

/** What the player offers the extensions' `control` calls (play, pause, next...). */
interface PlayerHooks {
    fun control(action: String, argument: Long?): Boolean
    fun nowPlayingJson(): String?
}

/** One installed extension, as the Extensions page shows it. */
data class InstalledExtension(
    val manifest: Manifest,
    val enabled: Boolean,
    /** The last failure of its script, if any. */
    val error: String?,
    val providesAudio: Boolean,
    val providesLyrics: Boolean,
    val sha256: String,
)

@Serializable
private data class ExtensionState(
    val enabled: Boolean = true,
    val granted: List<String> = emptyList(),
    /** Setting key to its value as JSON text. */
    val settings: Map<String, String> = emptyMap(),
    val sha256: String = "",
)

/**
 * Installs, runs and asks the extensions. Each one lives in `%APPDATA%\Orpheon\extensions\<id>\` (its package, its
 * state and its storage) and runs in the same sandbox as on the phone ([ExtensionRuntime]).
 */
class ExtensionManager(
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    private val sourceOrder: () -> List<String>,
) {
    var player: PlayerHooks? = null

    private val _installed = MutableStateFlow<List<InstalledExtension>>(emptyList())
    val installed: StateFlow<List<InstalledExtension>> = _installed.asStateFlow()

    private val _confirm = MutableStateFlow<ConfirmRequest?>(null)
    val confirm: StateFlow<ConfirmRequest?> = _confirm.asStateFlow()

    private val _logs = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val logs: StateFlow<Map<String, List<String>>> = _logs.asStateFlow()

    private val runtimes = ConcurrentHashMap<String, ExtensionRuntime>()
    private val storages = ConcurrentHashMap<String, FileStorage>()
    private val gate = Mutex()
    private val host = DesktopHost()

    companion object {
        const val OFFICIAL_INDEX = "https://raw.githubusercontent.com/kota-zo/myspoti-extensions/main/index.json"
        private const val MAX_DOWNLOAD = 32 * 1024 * 1024
    }

    init { reload() }

    private fun dirOf(id: String) = File(AppDirs.extensions, id.replace(Regex("[^A-Za-z0-9._-]"), "_"))

    private fun stateOf(id: String): ExtensionState =
        runCatching { AppJson.decodeFromString(ExtensionState.serializer(), File(dirOf(id), "state.json").readText()) }.getOrDefault(ExtensionState())

    private fun saveState(id: String, state: ExtensionState) {
        val d = dirOf(id).also { it.mkdirs() }
        File(d, "state.json").writeText(AppJson.encodeToString(ExtensionState.serializer(), state))
    }

    private fun readPackage(dir: File): ExtensionPackage? =
        runCatching { ExtensionPackage.read(File(dir, "package.zip").readBytes()) }.getOrNull()

    /** Reads what is on disk again. */
    fun reload() {
        val list = AppDirs.extensions.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { dir ->
            val pkg = readPackage(dir) ?: return@mapNotNull null
            val st = stateOf(pkg.manifest.id)
            describe(pkg.manifest, st, pkg.sha256)
        }.sortedBy { it.manifest.name.lowercase() }
        _installed.value = list
    }

    private fun describe(m: Manifest, st: ExtensionState, sha: String): InstalledExtension {
        val actions = m.actionSet()
        return InstalledExtension(
            manifest = m,
            enabled = st.enabled,
            error = runtimes[m.id]?.lastError,
            providesAudio = app.myspoti.extensions.Action.AUDIO_SOURCE in actions,
            providesLyrics = app.myspoti.extensions.Action.LYRICS_PROVIDE in actions,
            sha256 = sha,
        )
    }

    // ---- install -------------------------------------------------------------------------------------------

    /** Reads and checks a package without installing it: the window shows what it asks first. */
    fun preview(zip: ByteArray): ExtensionPackage = ExtensionPackage.read(zip)

    /** Installs the package with everything its manifest asks (the window already showed it to the user). */
    suspend fun install(zip: ByteArray): InstalledExtension = gate.withLock {
        withContext(Dispatchers.IO) {
            val pkg = ExtensionPackage.read(zip)
            val m = pkg.manifest
            val problems = m.problems()
            if (problems.isNotEmpty()) throw ExtensionException(problems.joinToString("; "))
            closeRuntime(m.id)
            val dir = dirOf(m.id).also { it.mkdirs() }
            File(dir, "package.zip").writeBytes(zip)
            val old = stateOf(m.id)
            saveState(m.id, old.copy(enabled = true, granted = m.asks().map { it.key }, sha256 = pkg.sha256))
            reload()
            _installed.value.first { it.manifest.id == m.id }
        }
    }

    fun uninstall(id: String) {
        closeRuntime(id)
        storages.remove(id)
        dirOf(id).deleteRecursively()
        reload()
    }

    fun setEnabled(id: String, on: Boolean) {
        saveState(id, stateOf(id).copy(enabled = on))
        if (!on) closeRuntime(id)
        reload()
    }

    // ---- download ------------------------------------------------------------------------------------------

    private suspend fun download(url: String): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", "Orpheon-Desktop").build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw ExtensionException("HTTP ${r.code} de ${URI(url).host}")
            val body = r.body
            val bytes = body.byteStream().use { it.readNBytes(MAX_DOWNLOAD + 1) }
            if (bytes.size > MAX_DOWNLOAD) throw ExtensionException("descarga de más de ${MAX_DOWNLOAD / 1024 / 1024} MB")
            bytes
        }
    }

    /**
     * The package for what the user typed: the address of a .zip, or a repository (`owner/name`, a GitHub, GitLab or
     * Codeberg address), read from its default branch.
     */
    suspend fun fetchPackage(source: String): ByteArray {
        val text = source.trim()
        if (text.startsWith("http", true) && text.substringBefore('?').endsWith(".zip", true) && GitHubRepo.parse(text) == null) {
            return Archive.toPackage(download(text))
        }
        val repo = GitHubRepo.parse(text) ?: throw ExtensionException("no es un repositorio ni una dirección .zip: $text")
        return Archive.toPackage(download(repo.archive(GitHubRepo.HEAD, false)))
    }

    /**
     * The extension store's list, built like the phone app's: the official index plus the extensions found by topic
     * ([Discovery.TOPIC]) on GitHub, GitLab and Codeberg. One source failing leaves the others; the error is only
     * raised when every source fails.
     */
    suspend fun storeIndex(): Catalog = coroutineScope {
        val errors = mutableListOf<String>()
        val official = async { runCatching { Catalog.parse(String(download(OFFICIAL_INDEX), Charsets.UTF_8)) } }
        val blockedJson = async { runCatching { BlockList.parse(String(download(GitHub.BLOCKED_URL), Charsets.UTF_8)) } }
        val found = async { runCatching { discover() } }
        val off = official.await().also { r -> r.exceptionOrNull()?.let { errors += "Lista oficial: ${it.message ?: it}" } }.getOrNull()
        val com = found.await().also { r -> r.exceptionOrNull()?.let { errors += "Comunidad: ${it.message ?: it}" } }.getOrNull()
        val extraBlocks = blockedJson.await().getOrNull()?.blocked.orEmpty()
        if (off == null && com == null) throw ExtensionException(errors.joinToString("; "))
        // The official (reviewed, hash-checked) entries win a tie.
        val entries = (off?.extensions.orEmpty() + com.orEmpty()).distinctBy { it.id }
        Catalog(name = "Orpheon", extensions = entries, blocked = off?.blocked.orEmpty() + extraBlocks)
    }

    /** The repositories with the topic on each host, with their manifests, as store entries. */
    private suspend fun discover(): List<Catalog.Entry> = coroutineScope {
        val failed = mutableListOf<String>()
        val repos = CodeHost.entries.map { h ->
            async {
                runCatching { Discovery.parse(h, String(download(Discovery.searchUrl(h)), Charsets.UTF_8)) }
                    .getOrElse { synchronized(failed) { failed += "${h.label}: ${it.message ?: it}" }; emptyList() }
            }
        }.awaitAll().flatten()
        if (failed.size == CodeHost.entries.size) throw ExtensionException(failed.joinToString("; "))
        val gate = Semaphore(8)
        repos.map { f ->
            async {
                gate.withPermit {
                    runCatching {
                        val url = f.manifestUrl() ?: return@runCatching null
                        Manifest.parse(String(download(url), Charsets.UTF_8)).takeIf { it.problems().isEmpty() }
                            ?.let { Discovery.entry(f, it.localized("en")) }
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull()
    }

    /** A store entry's package, checked against the index's hash and block list. */
    suspend fun fetchEntry(index: Catalog, entry: Catalog.Entry, indexUrl: String = OFFICIAL_INDEX): ByteArray {
        val bytes = if (entry.repo != null && entry.url.isBlank()) fetchPackage(entry.repo!!)
        else Archive.toPackage(download(Catalog.resolve(indexUrl, entry.url)))
        val sha = sha256(bytes)
        if (entry.sha256.isNotBlank() && !entry.sha256.equals(sha, ignoreCase = true)) {
            throw ExtensionException("el paquete no coincide con la suma de comprobación de la tienda: no se instaló")
        }
        index.blocks(entry.id, sha)?.let { throw ExtensionException("blocked by the store: ${it.reason.ifBlank { "no reason given" }}") }
        return bytes
    }

    /** What one round of automatic updating did. */
    data class AutoUpdateResult(val updated: List<String>, val needsReview: List<String>)

    /**
     * Updates the installed extensions that have a newer, compatible version in the store. An update that asks for
     * anything more than the installed version (a new action, a new network host) is NOT installed: the user reviews
     * it in the Store. An extension the user turned off stays off.
     */
    suspend fun autoUpdate(): AutoUpdateResult {
        val index = storeIndex()
        val updated = mutableListOf<String>()
        val review = mutableListOf<String>()
        for (have in _installed.value.toList()) {
            val entry = index.extensions.firstOrNull { it.id == have.manifest.id } ?: continue
            if (!entry.compatible(APP_VERSION) || entry.versionCode <= have.manifest.versionCode) continue
            try {
                val zip = fetchEntry(index, entry)
                val next = preview(zip).manifest
                if (next.versionCode <= have.manifest.versionCode) continue
                val before = have.manifest.declared()
                val more = next.declared().any { n -> before.firstOrNull { it.name == n.name }?.let { o -> !o.hosts.containsAll(n.hosts) } != false }
                if (more) { review += next.name; continue }
                install(zip)
                if (!have.enabled) setEnabled(have.manifest.id, false)
                updated += next.name
            } catch (e: Throwable) {
                host.log(have.manifest.id, "automatic update failed: ${e.message}")
            }
        }
        return AutoUpdateResult(updated, review)
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    // ---- settings ------------------------------------------------------------------------------------------

    fun settingValue(id: String, key: String): String? = stateOf(id).settings[key]

    /** Stores a setting ([json]: its value as JSON text; null: back to the default). */
    fun setSetting(id: String, key: String, json: String?) {
        val st = stateOf(id)
        saveState(id, st.copy(settings = if (json == null) st.settings - key else st.settings + (key to json)))
        runtimes[id]?.let { rt ->
            scope.launch(Dispatchers.IO) {
                runCatching { rt.emit(ExtensionRuntime.EVENT_SETTING, buildJsonObject { put("key", key) }.toString(), HookBudgets.SETTING) }
            }
        }
    }

    /** A button setting was pressed: the extension's `setting` event with `pressed`. */
    fun pressButton(id: String, key: String) {
        val rt = runtime(id) ?: return
        scope.launch(Dispatchers.IO) {
            runCatching { rt.emit(ExtensionRuntime.EVENT_SETTING, buildJsonObject { put("key", key); put("pressed", true) }.toString(), HookBudgets.SETTING) }
        }
    }

    // ---- running -------------------------------------------------------------------------------------------

    private fun closeRuntime(id: String) {
        runtimes.remove(id)?.let { runCatching { it.close() } }
    }

    /** The running extension [id], started on first use; null when it is off or its script does not load. */
    private fun runtime(id: String): ExtensionRuntime? {
        runtimes[id]?.takeIf { !it.closed }?.let { return it }
        val dir = dirOf(id)
        val pkg = readPackage(dir) ?: return null
        val st = stateOf(id)
        if (!st.enabled) return null
        return synchronized(this) {
            runtimes[id]?.takeIf { !it.closed } ?: run {
                val rt = ExtensionRuntime(pkg.manifest, pkg.script, host, st.granted.toSet())
                try {
                    rt.start()
                    runtimes[id] = rt
                    rt
                } catch (e: Exception) {
                    host.log(id, "does not load: ${e.message}")
                    runCatching { rt.close() }
                    null
                }
            }
        }
    }

    /** Enabled extensions that give a song's audio, in the user's order (the rest by name). */
    private fun orderedIds(): List<String> {
        val order = sourceOrder()
        val all = _installed.value.filter { it.enabled }.map { it.manifest.id }
        return order.filter { it in all } + all.filter { it !in order }
    }

    /** Asks the audio-source extensions in turn; the first answer wins. Null when none has the song. */
    suspend fun audioStream(song: Song, ahead: Boolean = false): AudioStream? = withContext(Dispatchers.IO) {
        val input = AudioQuery.toJson(song.toTrackInfo(), ahead)
        for (id in orderedIds()) {
            val item = _installed.value.firstOrNull { it.manifest.id == id } ?: continue
            if (!item.providesAudio) continue
            val rt = runtime(id) ?: continue
            val raw = try {
                rt.call(Hook.AUDIO_SOURCE, input, HookBudgets.of(Hook.AUDIO_SOURCE))
            } catch (e: ExtensionException) {
                host.log(id, "audio-source: ${e.message}")
                null
            } ?: continue
            val stream = runCatching { AudioStream.parse(raw) }.getOrNull() ?: continue
            return@withContext stream.copy(providerId = id)
        }
        null
    }

    /** Lyrics from the first extension that has them. */
    suspend fun lyrics(song: Song): LyricsResult? = withContext(Dispatchers.IO) {
        val input = song.toTrackInfo().toJson()
        for (id in orderedIds()) {
            val item = _installed.value.firstOrNull { it.manifest.id == id } ?: continue
            if (!item.providesLyrics) continue
            val rt = runtime(id) ?: continue
            val raw = try {
                rt.call(Hook.LYRICS, input, HookBudgets.of(Hook.LYRICS))
            } catch (e: ExtensionException) {
                host.log(id, "lyrics: ${e.message}")
                null
            } ?: continue
            val parsed = runCatching { LyricsResult.parse(raw, item.manifest.name) }.getOrNull() ?: continue
            return@withContext parsed
        }
        null
    }

    /** Tells the extensions that listen that a song started / ended (their `playback` event). Best effort. */
    fun emitPlayback(json: String) {
        scope.launch(Dispatchers.IO) {
            for (rt in runtimes.values) if (rt.listens(ExtensionRuntime.EVENT_PLAYBACK)) runCatching { rt.emit(ExtensionRuntime.EVENT_PLAYBACK, json, HookBudgets.TRACK) }
        }
    }

    fun shutdown() {
        runtimes.keys.toList().forEach(::closeRuntime)
    }

    fun clearLog(id: String) { _logs.update { it - id } }

    fun answerConfirm(allowed: Boolean) {
        _confirm.value?.answer?.complete(allowed)
        _confirm.value = null
    }

    // ---- the host the sandbox talks to ----------------------------------------------------------------------

    private inner class DesktopHost : Host {
        override fun log(extensionId: String, message: String) {
            val line = "${LocalDateTime.now().withNano(0)} $message"
            _logs.update { m -> m + (extensionId to ((m[extensionId].orEmpty() + line).takeLast(200))) }
        }

        override fun storage(extensionId: String): Storage = storages.getOrPut(extensionId) { FileStorage(File(dirOf(extensionId).also { it.mkdirs() }, "storage.json")) }

        override fun setting(extensionId: String, key: String): String? = stateOf(extensionId).settings[key]

        override fun nowPlaying(): String? = player?.nowPlayingJson()

        override fun control(extensionId: String, action: String, argument: Long?): Boolean = player?.control(action, argument) ?: false

        override suspend fun confirm(extensionId: String, text: String): Boolean {
            val request = ConfirmRequest(extensionId, text)
            _confirm.value = request
            return request.answer.await()
        }

        override fun notify(extensionId: String, text: String) = log(extensionId, "notify: $text")

        override fun userAgent(extensionId: String) = "Orpheon-Desktop-Extension ($extensionId)"
    }
}

/** An extension's own small store: key to JSON text, in a file. */
class FileStorage(private val file: File) : Storage {
    private val values = ConcurrentHashMap<String, String>().also { m ->
        runCatching { AppJson.decodeFromString(kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), kotlinx.serialization.serializer<String>()), file.readText()) }
            .getOrNull()?.let { m.putAll(it) }
    }

    @Synchronized private fun save() {
        runCatching {
            file.writeText(AppJson.encodeToString(kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), kotlinx.serialization.serializer<String>()), values.toMap()))
        }
    }

    override fun get(key: String): String? = values[key]
    override fun set(key: String, json: String) { values[key] = json; save() }
    override fun remove(key: String) { values.remove(key); save() }
    override fun size(): Int = values.entries.sumOf { it.key.length + it.value.length }
}

/** A setting's value as the JSON text a host answers with. */
fun jsonOf(type: String, input: String): String = when (type) {
    "toggle" -> if (input.equals("true", true)) "true" else "false"
    "number" -> input.trim().toDoubleOrNull()?.let { if (it % 1.0 == 0.0 && kotlin.math.abs(it) < 1e15) it.toLong().toString() else it.toString() } ?: "null"
    else -> JsonPrimitive(input).toString()
}

/** The text to edit for a stored JSON value (a string loses its quotes). */
fun textOf(json: String?): String {
    if (json == null) return ""
    return runCatching { val e: JsonElement = AppJson.parseToJsonElement(json); (e as? JsonPrimitive)?.content ?: json }.getOrDefault(json)
}
