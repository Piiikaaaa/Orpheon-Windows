/* SPDX-License-Identifier: GPL-3.0-only */
package app.orpheon.desktop

/** The version of this build, written into the app by Gradle (the release tag `windows-vX.Y.Z` sets it). */
val APP_VERSION: String = runCatching {
    AppState::class.java.getResourceAsStream("/orpheon-version.txt")?.use { String(it.readBytes()).trim() }
}.getOrNull().takeUnless { it.isNullOrBlank() } ?: "1.0.0"
