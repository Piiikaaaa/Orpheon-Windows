/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * A 10-band graphic equalizer on 16-bit little-endian interleaved PCM: one peaking biquad filter per band
 * (RBJ cookbook), the same bands as the phone app's.
 */
class Equalizer {
    companion object {
        val BANDS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f)
        val LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
        const val MAX_DB = 12f
        private const val Q = 1.41

        val PRESETS: Map<String, FloatArray> = linkedMapOf(
            "Flat" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            "Bass boost" to floatArrayOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
            "Treble boost" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f),
            "Vocal" to floatArrayOf(-2f, -2f, -1f, 1f, 3f, 4f, 3f, 1f, 0f, -1f),
            "Rock" to floatArrayOf(5f, 4f, 2f, -1f, -2f, -1f, 2f, 4f, 5f, 5f),
            "Pop" to floatArrayOf(-1f, 1f, 3f, 4f, 3f, 0f, -1f, -1f, 1f, 2f),
            "Electronic" to floatArrayOf(5f, 4f, 1f, 0f, -2f, 2f, 1f, 2f, 4f, 5f),
            "Classical" to floatArrayOf(4f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 4f),
        )
    }

    /** One band's coefficients, and its memory for each channel. */
    private class Band(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double, channels: Int) {
        val x1 = DoubleArray(channels)
        val x2 = DoubleArray(channels)
        val y1 = DoubleArray(channels)
        val y2 = DoubleArray(channels)
    }

    private class Chain(val bands: List<Band>, val preamp: Double)

    @Volatile private var chain: Chain? = null
    private var gains = FloatArray(BANDS.size)
    private var rate = 44_100
    private var channels = 2

    @Volatile var enabled: Boolean = false
        set(value) { field = value; rebuild() }

    /** The audio's format: called when a song starts. */
    @Synchronized
    fun configure(sampleRate: Int, channelCount: Int) {
        rate = sampleRate
        channels = channelCount.coerceAtLeast(1)
        rebuildLocked()
    }

    /** [dB] per band, each from -12 to +12. */
    @Synchronized
    fun setGains(dB: FloatArray) {
        gains = FloatArray(BANDS.size) { dB.getOrElse(it) { 0f }.coerceIn(-MAX_DB, MAX_DB) }
        rebuildLocked()
    }

    fun gains(): FloatArray = gains.copyOf()

    @Synchronized private fun rebuild() = rebuildLocked()

    private fun rebuildLocked() {
        if (!enabled || gains.all { it == 0f }) { chain = null; return }
        val bands = BANDS.indices.filter { gains[it] != 0f && BANDS[it] < rate / 2.2f }.map { i ->
            val a = 10.0.pow(gains[i] / 40.0)
            val w0 = 2 * PI * BANDS[i] / rate
            val alpha = sin(w0) / (2 * Q)
            val b0 = 1 + alpha * a
            val b1 = -2 * cos(w0)
            val b2 = 1 - alpha * a
            val a0 = 1 + alpha / a
            val a1 = -2 * cos(w0)
            val a2 = 1 - alpha / a
            Band(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0, channels)
        }
        // Headroom: the loudest boost is taken off first, so a boosted band does not clip.
        val headroom = gains.maxOrNull()?.coerceAtLeast(0f) ?: 0f
        chain = Chain(bands, 10.0.pow(-headroom / 20.0))
    }

    /** Filters [len] bytes of [buf] in place. */
    fun process(buf: ByteArray, len: Int) {
        val c = chain ?: return
        val ch = channels
        var i = 0
        var channel = 0
        while (i + 1 < len) {
            var x = ((buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)).toShort().toDouble() * c.preamp
            for (b in c.bands) {
                val y = b.b0 * x + b.b1 * b.x1[channel] + b.b2 * b.x2[channel] - b.a1 * b.y1[channel] - b.a2 * b.y2[channel]
                b.x2[channel] = b.x1[channel]; b.x1[channel] = x
                b.y2[channel] = b.y1[channel]; b.y1[channel] = y
                x = y
            }
            val s = x.toInt().coerceIn(-32768, 32767)
            buf[i] = s.toByte()
            buf[i + 1] = (s shr 8).toByte()
            i += 2
            channel = if (channel + 1 == ch) 0 else channel + 1
        }
    }
}
