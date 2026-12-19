/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.core

import app.myspoti.catalog.HttpFetch
import app.myspoti.catalog.LrcLib
import app.myspoti.catalog.ProviderChain
import app.myspoti.catalog.ReliableFetch
import app.myspoti.catalog.providerChain
import app.orpheon.desktop.data.Settings
import app.orpheon.desktop.ext.ExtensionManager
import okhttp3.OkHttpClient

const val USER_AGENT = "Orpheon-Desktop/1.0 (+https://github.com/kota-zo/Orpheon)"

/** The public catalogues (Deezer, iTunes, MusicBrainz...) in the order the user chose, rebuilt when that changes. */
class Catalogs(private val http: OkHttpClient, private val settings: () -> Settings) {
    private var built: ProviderChain? = null
    private var builtFor: Pair<List<String>, String>? = null

    @Synchronized
    fun chain(): ProviderChain {
        val s = settings()
        val key = s.providerOrder to s.countryCode
        built?.takeIf { builtFor == key }?.let { return it }
        return providerChain(http, USER_AGENT, s.countryCode, signedIn = null, order = s.providerOrder).also {
            built = it
            builtFor = key
        }
    }
}

/** A song's words: the extensions' first, then LRCLIB (free, open). */
class LyricsService(private val extensions: ExtensionManager, http: OkHttpClient) {
    private val lrclib = LrcLib(ReliableFetch(HttpFetch(http, USER_AGENT, 0), "lrclib"))

    suspend fun find(song: Song): Lyrics? {
        runCatching { extensions.lyrics(song) }.getOrNull()?.let { r ->
            return Lyrics(
                lines = r.lines.map { LyricLine(it.startMs, it.text, it.translation) },
                synced = r.synced,
                provider = r.provider,
            )
        }
        val found = runCatching {
            lrclib.lyrics(song.title, song.artist, song.album.ifBlank { null }, song.durationMs)
        }.getOrNull() ?: return null
        if (found.instrumental) return null
        found.synced?.takeIf { it.isNotBlank() }?.let { text ->
            val lines = Lrc.parse(text)
            if (lines.isNotEmpty()) return Lyrics(lines, true, "LRCLIB")
        }
        found.plain?.takeIf { it.isNotBlank() }?.let { return Lyrics(Lrc.plain(it), false, "LRCLIB") }
        return null
    }
}
