/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop.core

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import app.orpheon.desktop.data.AppDirs
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jaudiotagger.audio.AudioFileIO
import org.jetbrains.skia.Image

/** Covers: from the network (kept on disk), or the artwork inside a music file (`localcover:<path>`). */
class ImageLoader(private val http: OkHttpClient) {
    private val memory = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 160
    }

    suspend fun load(url: String): ImageBitmap? {
        synchronized(memory) { memory[url] }?.let { return it }
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = when {
                    url.startsWith("localcover:") -> localArtwork(url.removePrefix("localcover:"))
                    url.startsWith("file:") -> File(url.removePrefix("file:")).takeIf { it.isFile }?.readBytes()
                    else -> remote(url)
                }
                bytes?.let { Image.makeFromEncoded(it).toComposeImageBitmap() }
            }.getOrNull()
        }
        if (bitmap != null) synchronized(memory) { memory[url] = bitmap }
        return bitmap
    }

    private fun localArtwork(path: String): ByteArray? =
        AudioFileIO.read(File(path)).tag?.firstArtwork?.binaryData

    private fun remote(url: String): ByteArray? {
        val cached = File(AppDirs.covers, sha1(url))
        if (cached.isFile && cached.length() > 0) return cached.readBytes()
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        val bytes = http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) null else r.body.bytes()
        } ?: return null
        runCatching { cached.writeBytes(bytes) }
        return bytes
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
