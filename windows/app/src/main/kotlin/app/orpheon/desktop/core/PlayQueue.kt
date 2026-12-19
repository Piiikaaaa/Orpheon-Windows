/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.core

import kotlin.random.Random

/**
 * The play queue: the songs of the list being played, "Play next" songs that go first, shuffle (every song once
 * before any comes back, as on the phone) and repeat. Plain logic, no audio.
 */
class PlayQueue(private val random: Random = Random.Default) {
    var songs: List<Song> = emptyList()
        private set

    /** Position in [songs] of the song playing, or -1. */
    var index: Int = -1
        private set

    /** Songs added with "Play next" and "Add to queue", played before the rest of the list. */
    private val upNext = ArrayDeque<Song>()

    /** The song playing now when it came from [upNext] (so it is not in [songs]). */
    private var detached: Song? = null

    var shuffle: Boolean = false
        private set

    var repeat: RepeatMode = RepeatMode.OFF

    /** Shuffle's order: indexes of [songs], each once. [cursor] is the place of the current song in it. */
    private var order: MutableList<Int> = mutableListOf()
    private var cursor = 0

    val current: Song? get() = detached ?: songs.getOrNull(index)

    /** The songs waiting in "Play next" / "Add to queue". */
    val queued: List<Song> get() = upNext.toList()

    /** What plays after the current song in the list's own or shuffled order. */
    fun upcoming(limit: Int = 50): List<Song> {
        if (songs.isEmpty()) return emptyList()
        val rest = if (shuffle) order.drop(cursor + 1).map { songs[it] } else songs.drop(index + 1)
        return rest.take(limit)
    }

    /** Replaces the list and starts at [start]. */
    fun setList(list: List<Song>, start: Int = 0, shuffled: Boolean = shuffle) {
        songs = list
        index = if (list.isEmpty()) -1 else start.coerceIn(0, list.lastIndex)
        detached = null
        shuffle = shuffled
        rebuildOrder()
    }

    fun setShuffle(on: Boolean) {
        if (shuffle == on) return
        shuffle = on
        rebuildOrder()
    }

    private fun rebuildOrder() {
        order = songs.indices.toMutableList()
        if (shuffle && order.isNotEmpty()) {
            order.shuffle(random)
            // The song playing stays first.
            val at = order.indexOf(index)
            if (at > 0) { order.removeAt(at); order.add(0, index) }
            cursor = 0
        } else cursor = index.coerceAtLeast(0)
    }

    /** "Play next": before everything already queued. */
    fun playNext(list: List<Song>) { list.asReversed().forEach { upNext.addFirst(it) } }

    fun addToQueue(list: List<Song>) { upNext.addAll(list) }

    fun removeQueued(position: Int) { if (position in upNext.indices) upNext.removeAt(position) }

    fun clearQueued() = upNext.clear()

    fun moveQueued(from: Int, to: Int) {
        if (from !in upNext.indices || to !in upNext.indices || from == to) return
        val s = upNext.removeAt(from)
        upNext.add(to, s)
    }

    /** Plays the song at [position] of [songs] now. */
    fun jumpTo(position: Int): Song? {
        if (position !in songs.indices) return null
        index = position
        detached = null
        if (shuffle) cursor = order.indexOf(position).coerceAtLeast(0) else cursor = position
        return current
    }

    /** Plays the [position]th queued song now (the ones before it are dropped). */
    fun jumpToQueued(position: Int): Song? {
        if (position !in upNext.indices) return null
        repeat(position) { upNext.removeFirst() }
        detached = upNext.removeFirst()
        return detached
    }

    /**
     * The song after this one. [auto]: the song ended by itself, so "repeat one" repeats it; a tap on Next goes on.
     * Null at the end of the list (repeat off).
     */
    fun next(auto: Boolean): Song? {
        if (auto && repeat == RepeatMode.ONE) return current
        upNext.removeFirstOrNull()?.let { detached = it; return it }
        if (songs.isEmpty()) return null
        detached = null
        if (shuffle) {
            if (cursor + 1 < order.size) cursor++
            else if (repeat == RepeatMode.ALL || (!auto && repeat != RepeatMode.OFF)) {
                // A new round: every song again, the last one not first.
                val last = order.last()
                order.shuffle(random)
                if (order.size > 1 && order.first() == last) { order.removeAt(0); order.add(last) }
                cursor = 0
            } else return null
            index = order[cursor]
        } else {
            if (index + 1 < songs.size) index++
            else if (repeat == RepeatMode.ALL || (!auto && repeat == RepeatMode.ONE)) index = 0
            else return null
            cursor = index
        }
        return current
    }

    /** The song before this one; the first of the list stays where it is. */
    fun previous(): Song? {
        if (songs.isEmpty()) return current
        if (detached != null) { detached = null; return current }
        if (shuffle) {
            if (cursor > 0) cursor--
            index = order[cursor]
        } else if (index > 0) { index--; cursor = index }
        return current
    }

    /** Removes the song at [position] of the list. */
    fun removeFromList(position: Int) {
        if (position !in songs.indices) return
        val playing = index
        songs = songs.toMutableList().also { it.removeAt(position) }
        index = when {
            songs.isEmpty() -> -1
            position < playing -> playing - 1
            else -> playing.coerceAtMost(songs.lastIndex)
        }
        rebuildOrder()
    }
}
