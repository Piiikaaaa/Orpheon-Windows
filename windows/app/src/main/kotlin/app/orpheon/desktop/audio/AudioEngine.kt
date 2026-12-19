/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.audio

import java.io.File
import java.nio.ShortBuffer
import java.util.Base64
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.javacv.FFmpegFrameGrabber

/** Where the audio of a song is. */
sealed interface AudioSource {
    /** An address the source gave, with the headers it asked for. */
    data class Url(val url: String, val headers: Map<String, String> = emptyMap()) : AudioSource

    /** A file on the computer. */
    data class LocalFile(val path: String) : AudioSource

    /** An MPEG-DASH manifest (base64), as some sources give instead of an address. */
    data class DashManifest(val base64: String, val headers: Map<String, String> = emptyMap()) : AudioSource
}

/**
 * Plays one song at a time: FFmpeg (JavaCV) decodes whatever the source gives, [Equalizer] and the volume shape it,
 * and a `SourceDataLine` (WASAPI on Windows) plays it. Every command is safe to call from any thread.
 */
class AudioEngine(private val equalizer: Equalizer, private val listener: Listener) {
    interface Listener {
        /** The song reached its end by itself. */
        fun onEnded(token: Long)

        /** The song could not be opened or broke off. */
        fun onError(token: Long, message: String)

        /** The song opened: [durationMs] is 0 when unknown. */
        fun onReady(token: Long, durationMs: Long)

        /** The decoder is waiting for data (true) or plays again (false). */
        fun onBuffering(token: Long, buffering: Boolean)
    }

    @Volatile private var session: Session? = null
    @Volatile private var volume: Float = 0.8f
    @Volatile private var tokenCounter = 0L

    init {
        // FFmpeg's own messages are noise here: only real errors.
        runCatching { avutil.av_log_set_level(avutil.AV_LOG_ERROR) }
    }

    /**
     * Starts [source] at [startMs]. Returns the token the listener's calls carry, so that a late answer from a song
     * already replaced is told apart.
     */
    fun load(source: AudioSource, startMs: Long = 0, paused: Boolean = false): Long {
        stopSession()
        val token = ++tokenCounter
        val s = Session(token, source, startMs, paused)
        session = s
        s.start()
        return token
    }

    fun pause() { session?.paused = true }

    fun resume() { session?.paused = false }

    val isPaused: Boolean get() = session?.paused ?: true

    /** A song is open (playing or paused). */
    val isLoaded: Boolean get() = session != null

    fun seek(ms: Long) { session?.seekMs = ms.coerceAtLeast(0) }

    /** 0.0 to 1.0. */
    fun setVolume(level: Float) {
        volume = level.coerceIn(0f, 1f)
    }

    fun positionMs(): Long = session?.position() ?: 0

    fun durationMs(): Long = session?.durationMs ?: 0

    /** The audio's own format, once the song is open ("FLAC" is the source's to say; this is the decoded stream). */
    fun formatLabel(): String? = session?.formatLabel

    fun stop() = stopSession()

    private fun stopSession() {
        val s = session ?: return
        session = null
        s.halt()
    }

    private inner class Session(
        val token: Long,
        val source: AudioSource,
        val startMs: Long,
        startPaused: Boolean,
    ) : Thread("orpheon-audio-$token") {
        @Volatile var paused = startPaused
        @Volatile var seekMs = -1L
        @Volatile var durationMs = 0L
        @Volatile var formatLabel: String? = null
        @Volatile private var stopped = false
        @Volatile private var line: SourceDataLine? = null
        @Volatile private var baseMs = startMs
        @Volatile private var baseFrames = 0L
        @Volatile private var rate = 44_100
        private var tempManifest: File? = null

        init { isDaemon = true }

        fun halt() {
            stopped = true
            // Closing the line also frees a write that is waiting for room in a stopped line.
            runCatching { line?.stop(); line?.flush(); line?.close() }
        }

        fun position(): Long {
            val l = line ?: return baseMs
            val frames = (l.longFramePosition - baseFrames).coerceAtLeast(0)
            val pos = baseMs + frames * 1000 / rate
            return if (durationMs > 0) pos.coerceAtMost(durationMs) else pos
        }

        override fun run() {
            var grabber: FFmpegFrameGrabber? = null
            try {
                listener.onBuffering(token, true)
                grabber = open()
                val g = grabber
                durationMs = (g.lengthInTime / 1000).coerceAtLeast(0)
                rate = g.sampleRate.takeIf { it > 0 } ?: 44_100
                val channels = g.audioChannels.takeIf { it in 1..2 } ?: 2
                formatLabel = (if (rate % 1000 == 0) "${rate / 1000} kHz" else "%.1f kHz".format(java.util.Locale.ROOT, rate / 1000.0)) +
                    " · " + (if (channels == 1) "mono" else "stereo")
                equalizer.configure(rate, channels)

                val fmt = AudioFormat(rate.toFloat(), 16, channels, true, false)
                val l = AudioSystem.getSourceDataLine(fmt)
                // About half a second of audio in the device's buffer.
                l.open(fmt, rate * channels * 2 / 2)
                line = l
                if (stopped) return
                if (startMs > 0) g.timestamp = startMs * 1000
                baseMs = startMs
                baseFrames = l.longFramePosition
                listener.onReady(token, durationMs)
                listener.onBuffering(token, false)
                if (!paused) l.start()

                var wasPaused = paused
                var bytes = ByteArray(16 * 1024)
                while (!stopped) {
                    val wanted = seekMs
                    if (wanted >= 0) {
                        seekMs = -1
                        l.flush()
                        runCatching { g.timestamp = wanted * 1000 }
                        baseMs = wanted
                        baseFrames = l.longFramePosition
                    }
                    if (paused) {
                        if (!wasPaused) { l.stop(); wasPaused = true }
                        sleep(40)
                        continue
                    }
                    if (wasPaused) { l.start(); wasPaused = false }

                    val frame = g.grabSamples() ?: break
                    val buffer = frame.samples?.getOrNull(0) as? ShortBuffer ?: continue
                    val n = buffer.remaining()
                    if (n == 0) continue
                    if (bytes.size < n * 2) bytes = ByteArray(n * 2)
                    val start = buffer.position()
                    for (i in 0 until n) {
                        val v = buffer.get(start + i).toInt()
                        bytes[2 * i] = v.toByte()
                        bytes[2 * i + 1] = (v shr 8).toByte()
                    }
                    equalizer.process(bytes, n * 2)
                    applyVolume(bytes, n * 2)
                    l.write(bytes, 0, n * 2)
                }
                if (!stopped) {
                    l.drain()
                    listener.onEnded(token)
                }
            } catch (e: Throwable) {
                if (!stopped) listener.onError(token, e.message ?: e.javaClass.simpleName)
            } finally {
                runCatching { line?.stop(); line?.flush(); line?.close() }
                runCatching { grabber?.stop(); grabber?.release() }
                tempManifest?.delete()
            }
        }

        private fun applyVolume(buf: ByteArray, len: Int) {
            // A squared curve feels linear to the ear.
            val gain = volume * volume
            if (gain >= 0.999f) return
            var i = 0
            while (i + 1 < len) {
                val s = (((buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)).toShort() * gain).toInt()
                buf[i] = s.toByte()
                buf[i + 1] = (s shr 8).toByte()
                i += 2
            }
        }

        private fun open(): FFmpegFrameGrabber {
            val grabber: FFmpegFrameGrabber
            var headers: Map<String, String> = emptyMap()
            when (val src = source) {
                is AudioSource.LocalFile -> grabber = FFmpegFrameGrabber(File(src.path))
                is AudioSource.Url -> { grabber = FFmpegFrameGrabber(src.url); headers = src.headers }
                is AudioSource.DashManifest -> {
                    val f = File.createTempFile("orpheon-", ".mpd")
                    f.writeBytes(Base64.getMimeDecoder().decode(src.base64))
                    tempManifest = f
                    grabber = FFmpegFrameGrabber(f)
                    headers = src.headers
                    grabber.setOption("protocol_whitelist", "file,http,https,tcp,tls,crypto,data")
                }
            }
            grabber.audioChannels = 2
            grabber.sampleRate = 44_100
            grabber.sampleFormat = avutil.AV_SAMPLE_FMT_S16
            if (source !is AudioSource.LocalFile) {
                val userAgent = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
                userAgent?.let { grabber.setOption("user_agent", it) }
                val rest = headers.filterKeys { !it.equals("User-Agent", true) }
                if (rest.isNotEmpty()) grabber.setOption("headers", rest.entries.joinToString("") { "${it.key}: ${it.value}\r\n" })
                grabber.setOption("reconnect", "1")
                grabber.setOption("reconnect_streamed", "1")
                grabber.setOption("reconnect_delay_max", "5")
                // Microseconds: a network that stops answering ends the song with an error instead of hanging.
                grabber.setOption("rw_timeout", "15000000")
            }
            grabber.start()
            return grabber
        }
    }
}
