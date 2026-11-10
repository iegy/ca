import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

configurations.all {
    resolutionStrategy {
        // The Chromecast library asks for version ranges; pin them so builds are reproducible.
        force("com.fasterxml.jackson.core:jackson-annotations:2.17.2", "com.fasterxml.jackson.core:jackson-core:2.17.2", "com.fasterxml.jackson.core:jackson-databind:2.17.2")
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("uk.co.caprica:vlcj:4.8.3")
    implementation("net.java.dev.jna:jna-platform:5.17.0")
    implementation("net.jthink:jaudiotagger:3.0.1")
    implementation("org.json:json:20240303")
    implementation("com.google.zxing:core:3.5.3")
    implementation("su.litvak.chromecast:api-v2:0.11.3")
}

// ---- Shared sources: the Android app's UI and logic compile here unchanged (see src/main/kotlin/shim). ----
val appSrc = "../app/src/main/java"
val shared = listOf(
    "net/iegy/cassette/core/SubParser.kt",
    "net/iegy/cassette/ui/common/CassetteArt.kt",
    "net/iegy/cassette/ui/common/MoArt.kt",
    "net/iegy/cassette/ui/common/Retro.kt",
    "net/iegy/cassette/ui/common/Widgets.kt",
    "net/iegy/cassette/core/Formats.kt",
    "net/iegy/cassette/core/Media.kt",
    "net/iegy/cassette/core/Prefs.kt",
    "net/iegy/cassette/core/Mixtapes.kt",
    "net/iegy/cassette/core/Stats.kt",
    "net/iegy/cassette/core/Lyrics.kt",
    "net/iegy/cassette/core/SubtitleUtil.kt",
    "net/iegy/cassette/core/OpenSubs.kt",
    "net/iegy/cassette/playback/DeckProcessor.kt",
    "net/iegy/cassette/ui/audio/Deck.kt",
    "net/iegy/cassette/ui/audio/DeckMenu.kt",
    "net/iegy/cassette/ui/audio/Rack.kt",
    "net/iegy/cassette/ui/audio/TapeMenu.kt",
    "net/iegy/cassette/ui/video/VhsLibrary.kt",
    "net/iegy/cassette/ui/tour/Tour.kt",
    "net/iegy/cassette/ui/common/JisrPrompt.kt",
    "net/iegy/cassette/video/VideoUi.kt",
    "net/iegy/cassette/ui/net/NetworkScreen.kt",
    "net/iegy/cassette/ui/net/M3u.kt",
    "net/iegy/cassette/ui/settings/SettingsScreen.kt",
    "net/iegy/cassette/core/Backup.kt",
)
val sharedDir = layout.buildDirectory.dir("shared-src")
val syncShared by tasks.registering(Sync::class) {
    from(appSrc) { include(shared) }
    into(sharedDir)
}

// R.string / R.font ids generated from the Android resources, so `stringResource(R.string.x)` works on Windows.
val genR by tasks.registering {
    val res = file("../app/src/main/res")
    val out = layout.buildDirectory.dir("generated-r")
    inputs.dir(res); inputs.file("../app/build.gradle.kts"); outputs.dir(out)
    doLast {
        val names = Regex("""<string name="([A-Za-z0-9_]+)"""").findAll(File(res, "values/strings.xml").readText()).map { it.groupValues[1] }.toList()
        val fonts = File(res, "font").listFiles()!!.map { it.nameWithoutExtension }.sorted()
        val sb = StringBuilder("package net.iegy.cassette\n\n@Suppress(\"ClassName\", \"ObjectPropertyName\")\nobject R {\n")
        sb.append("    object string {\n"); names.forEachIndexed { i, n -> sb.append("        const val $n = $i\n") }; sb.append("    }\n")
        sb.append("    val stringNames = arrayOf(" + names.joinToString(",") { "\"$it\"" } + ")\n")
        sb.append("    object font {\n"); fonts.forEachIndexed { i, n -> sb.append("        const val $n = ${10000 + i}\n") }; sb.append("    }\n")
        sb.append("    private val fontNames = arrayOf(" + fonts.joinToString(",") { "\"$it\"" } + ")\n")
        sb.append("    fun fontName(id: Int) = fontNames[id - 10000]\n}\n")
        val dir = out.get().asFile.resolve("net/iegy/cassette"); dir.mkdirs()
        dir.resolve("R.kt").writeText(sb.toString())
        val gradle = file("../app/build.gradle.kts").readText()
        val vn = Regex("versionName = \"([^\"]+)\"").find(gradle)!!.groupValues[1]
        val vc = Regex("versionCode = (\\d+)").find(gradle)!!.groupValues[1]
        dir.resolve("BuildConfig.kt").writeText("package net.iegy.cassette\n\nobject BuildConfig {\n    const val VERSION_NAME = \"$vn\"\n    const val VERSION_CODE = $vc\n    const val DEBUG = false\n}\n")
    }
}

sourceSets.main {
    kotlin.srcDir(syncShared)
    kotlin.srcDir(genR)
    resources.srcDir(layout.buildDirectory.dir("shared-res"))
}
val syncRes by tasks.registering(Sync::class) {
    from("../app/src/main/res") { include("values/strings.xml", "values-ar/strings.xml"); into("strings") }
    from("../app/src/main/res/font") { into("font") }
    into(layout.buildDirectory.dir("shared-res"))
}
tasks.named("processResources") { dependsOn(syncRes) }

val appVersion: String = Regex("versionName = \"([^\"]+)\"").find(file("../app/build.gradle.kts").readText())!!.groupValues[1]

compose.desktop {
    application {
        mainClass = "net.iegy.cassette.desktop.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8", "-Djna.encoding=UTF-8", "-Xmx1g", "-XX:+UseG1GC")
        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "Cassette"
            packageVersion = appVersion
            description = "Cassette — retro audio & video player"
            vendor = "iegy.net"
            copyright = "© Mohammed Hussein · iegy.net"
            // jdeps' suggestion plus what is reached by reflection / at runtime: TLS, Arabic code pages for
            // subtitles (windows-1256 lives in jdk.charsets), mDNS for Chromecast, locales, accessibility.
            modules("java.instrument", "java.sql", "jdk.unsupported", "jdk.crypto.ec", "jdk.charsets", "java.naming",
                "java.net.http", "jdk.accessibility", "java.management", "java.prefs", "jdk.zipfs")
            // CI puts the two engines here: resources/windows/vlc and resources/windows/mpv.
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            val audio = listOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "ape", "alac", "aiff", "mka", "amr", "ac3", "dts", "m4b")
            val video = listOf("mp4", "mkv", "avi", "mov", "wmv", "webm", "flv", "m4v", "mpg", "mpeg", "ts", "m2ts", "mts", "3gp", "vob", "ogv", "rmvb", "divx", "f4v")
            audio.forEach { fileAssociation("audio/$it", it, "Cassette audio", project.file("icons/icon.ico")) }
            video.forEach { fileAssociation("video/$it", it, "Cassette video", project.file("icons/icon.ico")) }
            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menuGroup = "Cassette"
                shortcut = true
                menu = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "6f1c2a7e-3b9d-4c5e-9a41-0c7d5e2b8f13"
            }
        }
        buildTypes.release.proguard { isEnabled.set(false) }
    }
}

// Development: writes the runtime classpath so the app can be started directly (tests, screenshots).
tasks.register("writeClasspath") {
    dependsOn("jar")
    doLast {
        val cp = (configurations.getByName("runtimeClasspath").files + tasks.getByName("jar").outputs.files.files).joinToString(File.pathSeparator)
        layout.buildDirectory.file("classpath.txt").get().asFile.writeText(cp)
    }
}
