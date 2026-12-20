/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.core

import app.myspoti.extensions.PlaybackEvent
import app.orpheon.desktop.audio.AudioEngine
import app.orpheon.desktop.audio.AudioSource
import app.orpheon.desktop.audio.Equalizer
import app.orpheon.desktop.data.Library
import app.orpheon.desktop.data.SettingsStore
import app.orpheon.desktop.ext.ExtensionManager
import app.orpheon.desktop.ext.PlayerHooks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

sealed interface LyricsState {
    data object Idle : LyricsState
    data object Loading : LyricsState
    data object None : LyricsState
    data class Found(val lyrics: Lyrics) : LyricsState
}

data class PlayerUi(
    val song: Song? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val volume: Float = 0.8f,
    val error: String? = null,
    /** "Extension name · FLAC · 16-bit": where the sound comes from. */
    val sourceLabel: String? = null,
    /** What the player decodes ("44.1 kHz · stereo"). */
    val formatLabel: String? = null,
    /** "Play next" / "Add to queue" songs. */
    val queued: List<Song> = emptyList(),
    /** The rest of the list. */
    val upcoming: List<Song> = emptyList(),
    val lyrics: LyricsState = LyricsState.Idle,
    val sleepAtMs: Long = 0,
)

private class NoSource(message: String) : Exception(message)

/** The player: queue, shuffle, repeat, sources, lyrics, sleep timer. All state is in [ui]; commands may come from any thread. */
class PlayerController(
    private val scope: CoroutineScope,
    private val settings: SettingsStore,
    private val library: Library,
    private val extensions: ExtensionManager,
    private val catalogs: Catalogs,
    private val lyricsService: LyricsService,
) : AudioEngine.Listener, PlayerHooks {
    val equalizer = Equalizer()
    private val engine = AudioEngine(equalizer, this)
    private val queue = PlayQueue()

    private val _ui = MutableStateFlow(PlayerUi(volume = settings.state.value.volume, shuffle = settings.state.value.shuffle, repeat = settings.state.value.repeat))
    val ui: StateFlow<PlayerUi> = _ui.asStateFlow()

    @Volatile private var token = 0L
    private var loadJob: Job? = null
    private var lyricsJob: Job? = null
    private var sleepJob: Job? = null
    private var failures = 0
    /** The song that started and has not left yet: it leaves with exactly one `skip` or `end` event. */
    private var open: Song? = null

    init {
        engine.setVolume(settings.state.value.volume)
        queue.repeat = settings.state.value.repeat
        applyEqualizer()
        extensions.player = this
    }

    private fun applyEqualizer() {
        val s = settings.state.value
        equalizer.setGains(s.eqGains.toFloatArray())
        equalizer.enabled = s.eqEnabled
    }

    fun refreshEqualizer() = applyEqualizer()

    fun positionMs(): Long = engine.positionMs()

    val current: Song? get() = queue.current

    private fun publishQueue() = _ui.update { it.copy(queued = queue.queued, upcoming = queue.upcoming(100), shuffle = queue.shuffle, repeat = queue.repeat) }

    // ---- commands ------------------------------------------------------------------------------------------

    /** Plays [songs] from [start]; with shuffle on, [start] still plays first. */
    fun play(songs: List<Song>, start: Int = 0) {
        if (songs.isEmpty()) return
        queue.setList(songs, start, queue.shuffle)
        failures = 0
        startCurrent()
    }

    fun playOne(song: Song) = play(listOf(song), 0)

    /** Plays [songs] in a random order. */
    fun shufflePlay(songs: List<Song>) {
        if (songs.isEmpty()) return
        queue.setList(songs, songs.indices.random(), true)
        _ui.update { it.copy(shuffle = true) }
        settings.update { it.copy(shuffle = true) }
        failures = 0
        startCurrent()
    }

    fun playNext(songs: List<Song>) { queue.playNext(songs); publishQueue() }

    fun addToQueue(songs: List<Song>) { queue.addToQueue(songs); publishQueue() }

    fun removeQueued(position: Int) { queue.removeQueued(position); publishQueue() }

    fun clearQueued() { queue.clearQueued(); publishQueue() }

    fun jumpToUpcoming(song: Song) {
        val at = queue.songs.indexOfFirst { it.uri == song.uri }
        if (at >= 0 && queue.jumpTo(at) != null) { failures = 0; startCurrent() }
    }

    fun jumpToQueued(position: Int) {
        if (queue.jumpToQueued(position) != null) { failures = 0; startCurrent() }
    }

    fun toggle() {
        val ui = _ui.value
        if (ui.song == null) return
        // A song still opening: wait for it.
        if (loadJob?.isActive == true && !engine.isLoaded) return
        if (!engine.isLoaded || ui.error != null) { failures = 0; startCurrent(); return }
        if (engine.isPaused) resume() else pause()
    }

    fun pause() { engine.pause(); _ui.update { it.copy(playing = false) } }

    fun resume() {
        if (_ui.value.song == null) return
        engine.resume()
        _ui.update { it.copy(playing = true) }
    }

    fun next() {
        val n = queue.next(auto = false)
        if (n == null) { stopPlayback(); return }
        failures = 0
        startCurrent()
    }

    fun previous() {
        // A song well under way restarts, as everywhere.
        if (engine.positionMs() > 3_000) { engine.seek(0); return }
        queue.previous() ?: return
        failures = 0
        startCurrent()
    }

    fun seek(ms: Long) = engine.seek(ms)

    fun setVolume(v: Float) {
        engine.setVolume(v)
        _ui.update { it.copy(volume = v) }
        settings.update { it.copy(volume = v) }
    }

    fun setShuffle(on: Boolean) {
        queue.setShuffle(on)
        publishQueue()
        settings.update { it.copy(shuffle = on) }
    }

    fun cycleRepeat() {
        queue.repeat = when (queue.repeat) { RepeatMode.OFF -> RepeatMode.ALL; RepeatMode.ALL -> RepeatMode.ONE; RepeatMode.ONE -> RepeatMode.OFF }
        publishQueue()
        settings.update { it.copy(repeat = queue.repeat) }
    }

    /** Pauses after [minutes] (0 turns the timer off). */
    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) { _ui.update { it.copy(sleepAtMs = 0) }; return }
        val at = System.currentTimeMillis() + minutes * 60_000L
        _ui.update { it.copy(sleepAtMs = at) }
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            // A gentle end: the volume goes down for a few seconds.
            val v = _ui.value.volume
            for (i in 10 downTo 0) { engine.setVolume(v * i / 10f); delay(400) }
            pause()
            engine.setVolume(v)
            _ui.update { it.copy(sleepAtMs = 0) }
        }
    }

    fun shutdown() {
        engine.stop()
        extensions.shutdown()
    }

    private fun stopPlayback() {
        closeOpen("end", "stop")
        engine.stop()
        token = 0
        _ui.update { it.copy(playing = false, buffering = false, durationMs = 0) }
    }

    // ---- loading a song ------------------------------------------------------------------------------------

    private fun startCurrent() {
        val song = queue.current ?: return
        loadJob?.cancel()
        closeOpen("skip", "forward")
        publishQueue()
        _ui.update { it.copy(song = song, buffering = true, playing = false, error = null, sourceLabel = null, formatLabel = null, durationMs = song.durationMs) }
        loadLyrics(song)
        loadJob = scope.launch {
            try {
                val (source, label) = withContext(Dispatchers.IO) { resolve(song) }
                val t = engine.load(source, 0, paused = false)
                token = t
                open = song
                _ui.update { it.copy(sourceLabel = label, playing = true) }
                library.played(song)
                emitPlayback("start", song, 0)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                fail(song, e.message ?: "No se pudo reproducir esta canción")
            }
        }
    }

    private suspend fun resolve(song: Song): Pair<AudioSource, String?> {
        song.localPath?.let { return AudioSource.LocalFile(it) to "Archivo de este equipo" }
        // The recording's ISRC tells the same song apart across sources.
        val withIsrc = if (song.isrc != null) song else song.copy(
            isrc = runCatching { withTimeout(4_000) { catalogs.chain().isrc(song.uri) } }.getOrNull(),
        )
        val stream = extensions.audioStream(withIsrc)
            ?: throw NoSource("Ninguna fuente de audio tiene esta canción. Instala o activa una extensión de fuente de audio en Extensiones.")
        val manifest = stream.manifest
        val source = if (!manifest.isNullOrEmpty()) AudioSource.DashManifest(manifest, stream.headers) else AudioSource.Url(stream.url, stream.headers)
        val name = stream.providerId?.let { id -> extensions.installed.value.firstOrNull { it.manifest.id == id }?.manifest?.name }
        return source to listOfNotNull(name, stream.qualityLabel()).joinToString(" · ").ifBlank { null }
    }

    private fun fail(song: Song, message: String) {
        _ui.update { it.copy(buffering = false, playing = false, error = "${song.title}: $message") }
        failures++
        // A song with no source is skipped; after three in a row the player stops instead of running through the list.
        if (failures < 3 && queue.next(auto = true) != null) {
            scope.launch {
                delay(900)
                if (_ui.value.error != null) startCurrent()
            }
        }
    }

    private fun loadLyrics(song: Song) {
        lyricsJob?.cancel()
        _ui.update { it.copy(lyrics = LyricsState.Loading) }
        lyricsJob = scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { lyricsService.find(song) }.getOrNull() }
            _ui.update { it.copy(lyrics = if (found == null) LyricsState.None else LyricsState.Found(found)) }
        }
    }

    // ---- events from the audio thread ----------------------------------------------------------------------

    override fun onReady(token: Long, durationMs: Long) {
        scope.launch {
            if (token != this@PlayerController.token) return@launch
            failures = 0
            _ui.update { it.copy(durationMs = durationMs.takeIf { d -> d > 0 } ?: it.durationMs, buffering = false, formatLabel = engine.formatLabel()) }
        }
    }

    override fun onBuffering(token: Long, buffering: Boolean) {
        scope.launch {
            if (token == this@PlayerController.token) _ui.update { it.copy(buffering = buffering) }
        }
    }

    override fun onEnded(token: Long) {
        scope.launch {
            if (token != this@PlayerController.token) return@launch
            closeOpen("end", "finished")
            val n = queue.next(auto = true)
            if (n == null) stopPlayback() else startCurrent()
        }
    }

    override fun onError(token: Long, message: String) {
        scope.launch {
            if (token != this@PlayerController.token) return@launch
            queue.current?.let { fail(it, message) }
        }
    }

    // ---- extensions ----------------------------------------------------------------------------------------

    override fun control(action: String, argument: Long?): Boolean {
        when (action) {
            "play" -> scope.launch { if (_ui.value.playing) Unit else toggle() }
            "pause" -> scope.launch { pause() }
            "next" -> scope.launch { next() }
            "previous" -> scope.launch { previous() }
            "seek" -> { if (argument == null) return false; seek(argument) }
            else -> return false
        }
        return true
    }

    override fun nowPlayingJson(): String? = queue.current?.toTrackInfo()?.toJson()

    /** Sends the leaving event of the song that was playing, once. */
    private fun closeOpen(type: String, reason: String) {
        val song = open ?: return
        open = null
        val at = if (reason == "finished") song.durationMs else engine.positionMs()
        emitPlayback(type, song, at, reason)
    }

    private fun emitPlayback(type: String, song: Song, at: Long, reason: String? = if (type == "start") "play" else null) {
        runCatching {
            val track = song.toTrackInfo()
            val e = PlaybackEvent(
                type, track, positionMs = at, durationMs = song.durationMs, timestamp = System.currentTimeMillis(),
                source = PlaybackEvent.LOCAL, contextUri = "", shuffle = queue.shuffle, reason = reason, playedMs = at,
                origin = if (song.isLocal) PlaybackEvent.ORIGIN_LOCAL_FILE else PlaybackEvent.ORIGIN_AUDIO_SOURCE, providerId = null,
            )
            extensions.emitPlayback(e.toJson())
        }
    }
}
