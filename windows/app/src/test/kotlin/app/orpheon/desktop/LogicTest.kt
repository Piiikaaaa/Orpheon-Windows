/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop

import app.orpheon.desktop.audio.Equalizer
import app.orpheon.desktop.core.Lrc
import app.orpheon.desktop.core.PlayQueue
import app.orpheon.desktop.core.RepeatMode
import app.orpheon.desktop.core.Song
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LrcTest {
    @Test fun parsesTimesAndSkipsHeaders() {
        val l = Lrc.parse("[ar:X]\n[00:12.50] Hello\n[00:01.5]First\n[01:02.05][00:30.00] Twice\nno tag")
        assertEquals(listOf(1500L, 12500L, 30000L, 62050L), l.map { it.timeMs })
        assertEquals(listOf("First", "Hello", "Twice", "Twice"), l.map { it.text })
    }

    @Test fun findsTheActiveLine() {
        val l = Lrc.parse("[00:01.00]a\n[00:05.00]b\n[00:09.00]c")
        assertEquals(-1, Lrc.activeIndex(l, 0))
        assertEquals(0, Lrc.activeIndex(l, 1000))
        assertEquals(1, Lrc.activeIndex(l, 8999))
        assertEquals(2, Lrc.activeIndex(l, 60000))
    }
}

class PlayQueueTest {
    private val songs = (1..5).map { Song("u$it", "t$it", "a") }

    @Test fun playsInOrderAndQueuedSongsGoFirst() {
        val q = PlayQueue(Random(1))
        q.setList(songs, 0, false)
        assertEquals("u2", q.next(true)?.uri)
        q.playNext(listOf(Song("p1", "p", "a"), Song("p2", "p", "a")))
        q.addToQueue(listOf(Song("q", "q", "a")))
        assertEquals(listOf("p1", "p2", "q"), List(3) { q.next(false)?.uri })
        assertEquals("u3", q.next(false)?.uri)
        assertEquals("u2", q.previous()?.uri)
    }

    @Test fun endsOrRepeats() {
        val q = PlayQueue(Random(1))
        q.setList(songs, 4, false)
        assertNull(q.next(true))
        q.repeat = RepeatMode.ALL
        assertEquals("u1", q.next(true)?.uri)
        q.repeat = RepeatMode.ONE
        assertEquals("u1", q.next(true)?.uri)
        assertEquals("u2", q.next(false)?.uri)
    }

    @Test fun shuffleIsOncePerSongAndStartsOnTheCurrent() {
        val q = PlayQueue(Random(7))
        q.setList(songs, 2, true)
        val seen = mutableListOf(q.current!!.uri)
        while (true) seen += (q.next(true) ?: break).uri
        assertEquals("u3", seen.first())
        assertEquals(5, seen.toSet().size)
        assertEquals(5, seen.size)
    }

    @Test fun removingBeforeTheCurrentKeepsIt() {
        val q = PlayQueue(Random(2))
        q.setList(songs, 2, false)
        q.removeFromList(0)
        assertEquals("u3", q.current?.uri)
    }
}

class EqualizerTest {
    private fun tone(freq: Double, n: Int = 44_100): ByteArray {
        val b = ByteArray(n * 4)
        for (i in 0 until n) {
            val v = (sin(2 * PI * freq * i / 44_100) * 8000).toInt().toShort()
            for (ch in 0..1) { b[i * 4 + ch * 2] = v.toByte(); b[i * 4 + ch * 2 + 1] = (v.toInt() shr 8).toByte() }
        }
        return b
    }

    private fun rms(b: ByteArray, from: Int): Double {
        var s = 0.0; var c = 0; var i = from
        while (i + 1 < b.size) { val v = ((b[i].toInt() and 0xFF) or (b[i + 1].toInt() shl 8)).toShort().toDouble(); s += v * v; c++; i += 4 }
        return sqrt(s / c)
    }

    @Test fun flatIsTransparentAndABandBoostsItsFrequency() {
        val eq = Equalizer().also { it.configure(44_100, 2); it.enabled = true }
        val flat = tone(1000.0)
        val reference = rms(flat, 88_200)
        eq.process(flat, flat.size)
        assertTrue(abs(rms(flat, 88_200) - reference) < 1.0)

        eq.setGains(FloatArray(10).also { it[5] = 12f })
        val boosted = tone(1000.0).also { eq.process(it, it.size) }
        eq.configure(44_100, 2)
        val other = tone(125.0).also { eq.process(it, it.size) }
        assertTrue(rms(boosted, 88_200) > rms(other, 88_200) * 3)
    }
}
