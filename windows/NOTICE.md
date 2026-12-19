# Notices for Orpheon for Windows

Orpheon for Windows is a derivative of Orpheon (https://github.com/kota-zo/Orpheon), © its authors, GPL-3.0-only.
It includes the unchanged sources of the `:api`, `:catalog` and `:extensions` modules from `../base`.
The Orpheon notices in `../THIRD_PARTY_NOTICES.md` apply to those modules.

Added by this port:

| Component | Licence | Used for |
|---|---|---|
| JavaCV / JavaCPP (bytedeco) | Apache-2.0 | calling FFmpeg from Kotlin |
| FFmpeg (bytedeco build) | LGPL-2.1+ / GPL-2+ depending on the build | decoding audio |
| jaudiotagger | LGPL-2.1 | tags and cover art of local files |
| JetBrains Compose Multiplatform | Apache-2.0 | the user interface |
| OkHttp, kotlinx.coroutines, kotlinx.serialization | Apache-2.0 | network, async, JSON |

The Immersive look is credited to BitChord (https://github.com/kushagrasinghx/BitChord), as in Orpheon.
