# Orpheon for Windows 11 (64-bit)

A desktop port of [Orpheon](https://github.com/kota-zo/Orpheon), the extension-based music player for Android.
It is a separate Gradle build in this folder (Compose Multiplatform Desktop) that **reuses the phone app's plain-JVM
modules** (`:api`, `:catalog`, `:extensions`, in `../base`) and needs no Android SDK.

Licence: **GPL-3.0-only**, like Orpheon (see `../LICENSE`). If you share a build, the source must stay available under
the same licence and the credits (Orpheon by kota-zo; the Immersive look comes from BitChord) must stay.

## What it does

| | |
|---|---|
| Search and browse | Songs, albums, artists, discographies, related artists (public catalogues, the phone app's own code) |
| Playback | Queue, "Play next", shuffle (every song once), repeat, volume, sleep timer, 10-band equalizer |
| Formats | Anything FFmpeg reads: MP3, AAC/M4A, FLAC, Opus, Vorbis, WAV, DASH manifests |
| Sources | The same **extensions** as the phone app (same sandbox): audio sources, lyrics, scrobblers; install from the official store, a GitHub repository, a .zip |
| Lyrics | Synced lyrics (extensions first, then LRCLIB), click a line to jump |
| Library | Liked songs, playlists, history; your own music folders (tags and cover art read from the files) |
| Windows | Tray icon (keeps playing when the window is closed), media keys and Ctrl+←/→/P while the window has focus |

Not in this version (they need the phone's hardware or Android services): AutoMix, downloads, Chromecast / Android Auto,
Wear OS, widgets, the Android share sheet. Orpheon plays nothing by itself: catalogue songs need an audio-source
extension (Extensions → Store); songs from your own folders play without one.

## Get the installer (no programming)

1. Put this repository on GitHub (fork it, or push the folder).
2. **Actions → "Orpheon for Windows" → Run workflow.** About 10 minutes.
3. Download the artifact **Orpheon-Windows**: an `.msi`, an `.exe` installer and a portable `.zip` (unzip and run `Orpheon\Orpheon.exe`).

Pushing a tag such as `windows-v1.0.0` also attaches the files to a GitHub release.

## Build it yourself

You need a 64-bit Windows 10/11 with **JDK 21** (for example Temurin) and, for the `.msi`/`.exe`, the free
[WiX Toolset 3.x](https://wixtoolset.org/) (`winget install WiXToolset.WiXToolset`; the portable folder needs neither).

```bat
cd windows
gradlew.bat :app:test
gradlew.bat :app:run                    :: run it
gradlew.bat :app:createDistributable    :: portable folder: app\build\compose\binaries\main\app\Orpheon
gradlew.bat :app:packageMsi :app:packageExe
```

Your data (settings, playlists, installed extensions) is in `%APPDATA%\Orpheon`.

## Layout

```
app/src/main/kotlin/app/orpheon/desktop/
  audio/    AudioEngine (FFmpeg decode -> javax.sound), Equalizer
  core/     PlayQueue, PlayerController, Lrc, Models, Services (catalogues, lyrics), Images
  data/     settings and library files, local music scan
  ext/      ExtensionManager: install, run, settings of extensions (the phone app's runtime)
  ui/       Compose screens
```

`PlayQueue`, `Lrc` and `Equalizer` have unit tests (`app/src/test`), run by the workflow before it packages.

## Status

This port was written without access to a Windows machine or to Maven, so the first run of the workflow is its first
compile. If it fails, the log names the file and line: fix and run again.

---

## Resumen en español

Versión de escritorio de Orpheon para **Windows 11 de 64 bits**. Para obtener el instalador: sube el repositorio a
GitHub, abre **Actions → "Orpheon for Windows" → Run workflow** y descarga el artefacto **Orpheon-Windows**
(`.msi`, `.exe` y una versión portable en `.zip`). Los datos se guardan en `%APPDATA%\Orpheon`.
Las canciones del catálogo necesitan una extensión de fuente de audio (pestaña Extensiones → Tienda); la música de tus
carpetas se reproduce sin extensiones. Licencia GPL-3.0: si compartes una versión, debes mantener la licencia, los
créditos y el código fuente disponible.
