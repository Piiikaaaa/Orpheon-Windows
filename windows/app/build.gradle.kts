import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Orpheon for Windows 11 (64-bit): the desktop app.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

// The release workflow passes the tag's number (-PappVersion=1.2.3); the app learns it from a generated resource.
val appVersion: String = (findProperty("appVersion") as String?)?.takeIf { Regex("""\d+\.\d+\.\d+""").matches(it) } ?: "1.0.0"
// FFmpeg (through JavaCV) decodes every format the sources bring: MP3, AAC/M4A, FLAC, Opus, Vorbis, DASH...
val javacvVersion = "1.5.12"
val ffmpegVersion = "7.1.1-$javacvVersion"

kotlin {
    jvmToolchain(17)
}

dependencies {
    // Orpheon's own code, shared with the phone app.
    implementation(project(":api"))
    implementation(project(":catalog"))
    implementation(project(":extensions"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.foundation)
    implementation(compose.ui)

    implementation(libs.coroutines.core)
    implementation(libs.coroutines.swing)
    implementation(libs.serialization.json)
    implementation(libs.okhttp)

    // Audio: JavaCV's FFmpeg decodes, javax.sound plays (WASAPI on Windows).
    implementation("org.bytedeco:javacv:$javacvVersion") {
        // Only the FFmpeg half of JavaCV is used.
        listOf(
            "opencv", "openblas", "flycapture", "libdc1394", "libfreenect", "libfreenect2", "librealsense",
            "librealsense2", "videoinput", "artoolkitplus", "flandmark", "leptonica", "tesseract",
        ).forEach { exclude(group = "org.bytedeco", module = it) }
    }
    implementation("org.bytedeco:ffmpeg:$ffmpegVersion")
    implementation("org.bytedeco:ffmpeg:$ffmpegVersion:windows-x86_64")
    implementation("org.bytedeco:javacpp:$javacvVersion:windows-x86_64")

    // Tags and covers of the files on the computer.
    implementation("net.jthink:jaudiotagger:3.0.1")

    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}

val versionDir = layout.buildDirectory.dir("generated/version")
val writeVersion by tasks.registering {
    val out = versionDir.map { it.file("orpheon-version.txt") }
    inputs.property("version", appVersion)
    outputs.file(out)
    doLast { out.get().asFile.apply { parentFile.mkdirs(); writeText(appVersion) } }
}
sourceSets.main { resources.srcDir(versionDir) }
tasks.named("processResources") { dependsOn(writeVersion) }

compose.desktop {
    application {
        mainClass = "app.orpheon.desktop.MainKt"
        jvmArgs += listOf("-Xmx1g", "-Dfile.encoding=UTF-8", "-Dsun.java2d.d3d=true")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Orpheon"
            packageVersion = appVersion
            description = "Orpheon: an extension-based music player"
            copyright = "Orpheon authors. GPL-3.0-only."
            vendor = "Orpheon"
            licenseFile.set(rootProject.file("../LICENSE"))
            // TLS (jdk.crypto.ec), logging, naming...: the whole runtime, so nothing a library needs is cut away.
            includeAllModules = true

            windows {
                menuGroup = "Orpheon"
                shortcut = true
                perUserInstall = true
                dirChooser = true
                iconFile.set(project.file("icons/orpheon.ico"))
                // Fixed, so that a new version updates the installed one instead of installing next to it.
                upgradeUuid = "b1c0d6a4-5a4e-4c52-9d3e-0f1d2a7b9c11"
            }
        }
    }
}
