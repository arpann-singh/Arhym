plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    application
}

evaluationDependsOn(":core")
evaluationDependsOn(":desktop")

val coreSources = rootProject.file("core/src/main/java")
val desktopShimKotlin = rootProject.file("desktop/src/shim/kotlin")
val desktopShimJava = rootProject.file("desktop/src/shim/java")

val sharedFromCore = listOf(
    "com/opentune/data/innertube/Innertube.kt",
    "com/opentune/data/innertube/InnertubeParser.kt",
    "com/opentune/data/innertube/PlayerClient.kt",
    "com/opentune/data/innertube/SupportedLocales.kt",
    "com/opentune/data/podcasts/PodcastParser.kt",
    "com/opentune/data/podcasts/PodcastModels.kt",
    "com/opentune/data/Http.kt",
    "com/opentune/data/DebugLog.kt",
    "com/opentune/data/AppLog.kt",
    "com/opentune/data/TrackIds.kt",
    "com/opentune/data/UnmeteredNetwork.kt",
    "com/opentune/data/settings/AppSettings.kt",
    "com/opentune/playback/AudioOutputs.kt",
    "com/opentune/data/history/ListeningHistoryTarget.kt",
    "com/opentune/data/radio/Radio.kt",
    "com/opentune/playback/QueueTools.kt",
    "com/opentune/data/library/SongNames.kt",
    "com/opentune/data/SavedFile.kt",
    "com/opentune/data/covers/ArtistSignatures.kt",
    "com/opentune/data/search/SearchEngine.kt",
    "com/opentune/data/lyrics/LyricsRepository.kt",
    "com/opentune/data/lyrics/LyricsDisk.kt",
    "com/opentune/data/lyrics/PodcastTranscripts.kt",
    "com/opentune/data/lyrics/LyricsTranslator.kt",
    "com/opentune/data/lyrics/LyricsQuality.kt",
    "com/opentune/data/lyrics/BetterLyrics.kt",
    "com/opentune/data/lyrics/KuGou.kt",
    "com/opentune/data/lyrics/LyricsPlus.kt",
    "com/opentune/data/lyrics/LrcRed.kt",
    "com/opentune/data/lyrics/Paxsenix.kt",
    "com/opentune/data/lyrics/NetEase.kt",
    "com/opentune/data/lyrics/SimpMusic.kt",
    "com/opentune/data/lyrics/YouTubeCaptions.kt",
    "com/opentune/data/metadata/Deezer.kt",
    "com/opentune/data/metadata/AppleWebToken.kt",
    "com/opentune/data/subsonic/Subsonic.kt",
    "com/opentune/data/addons/AddonModels.kt",
    "com/opentune/data/config/RemoteConfig.kt",
    "com/opentune/data/account/AccountStore.kt",
    "com/opentune/data/SecretSealer.kt",
    "com/opentune/data/account/SessionPairing.kt",
    "com/opentune/data/account/Lan.kt",
    "com/opentune/data/together/Nostr.kt",
    "com/opentune/data/together/Messages.kt",
    "com/opentune/data/together/RoomSession.kt",
    "com/opentune/data/together/VoiceFrames.kt",
    "com/opentune/data/connect/ConnectGroup.kt",
    "com/opentune/data/connect/ConnectMessages.kt",
    "com/opentune/data/connect/ConnectSession.kt",
)

val newPipeJar = tasks.register<Jar>("newPipeForBot") {
    archiveFileName.set("NewPipeExtractor-bot.jar")
    destinationDirectory.set(layout.buildDirectory.dir("stripped-libs"))
    val stripped = rootProject.project(":core").tasks.named("stripNewPipeExtractorUtils")
    dependsOn(stripped)
    from(stripped.map { zipTree(it.outputs.files.singleFile) }) {
        exclude("org/schabi/newpipe/extractor/utils/JavaScript.class")
    }
}

val nativePlatform = run {
    val os = System.getProperty("os.name").lowercase()
    when {
        os.contains("win") -> "windows-x86_64"
        os.contains("mac") -> "macosx-x86_64"
        else -> "linux-x86_64"
    }
}

kotlin {
    jvmToolchain(21)
}

sourceSets {
    main {
        kotlin {
            srcDir("src/main/kotlin")
            srcDir(coreSources)
            srcDir(desktopShimKotlin)
            include(
                "com/arhym/discord/**",
                "com/opentune/core/**",
                "com/opentune/desktop/**",
                "shim_i18n/**",
                "shim/AndroidX.kt",
                "shim/Downloads.kt",
                "shim/LocalMusic.kt",
                "shim/Podcasts.kt",
                "shim/StreamResolver.kt",
                "shim/Together.kt",
            )
            include(sharedFromCore.filter { it.endsWith(".kt") })
        }
        java {
            srcDir(coreSources)
            srcDir(desktopShimJava)
            include("android/**", "org/schabi/newpipe/extractor/utils/**")
            include(sharedFromCore.filter { it.endsWith(".java") })
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("net.dv8tion:JDA:6.3.1")
    implementation("moe.kyokobot.libdave:adapter-jda:0.1.2")
    implementation("moe.kyokobot.libdave:impl-jni:0.1.2")
    runtimeOnly("moe.kyokobot.libdave:natives-win-x86-64:0.1.3")
    runtimeOnly("moe.kyokobot.libdave:natives-linux-x86-64:0.1.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("io.ktor:ktor-client-core:3.5.2")
    implementation("io.ktor:ktor-client-okhttp:3.5.2")
    implementation("io.ktor:ktor-client-content-negotiation:3.5.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.5.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    implementation("com.google.zxing:core:3.5.4")
    implementation("org.slf4j:slf4j-simple:2.0.18")

    // NewPipe + JS engines for YouTube stream extraction
    implementation(files(newPipeJar))
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("com.google.code.findbugs:jsr305:3.0.2")
    implementation("com.google.protobuf:protobuf-javalite:4.35.0")
    implementation("org.graalvm.polyglot:polyglot:24.1.2")
    implementation("org.graalvm.polyglot:js-community:24.1.2")
    implementation("org.mozilla:rhino:1.8.1")
    implementation("org.mozilla:rhino-engine:1.8.1")

    // Bundled FFmpeg binary for 48kHz stereo PCM streaming into Discord voice channels
    implementation("org.bytedeco:ffmpeg:7.1.1-1.5.12")
    implementation("org.bytedeco:ffmpeg:7.1.1-1.5.12:$nativePlatform")
    implementation("org.bytedeco:javacpp:1.5.12:$nativePlatform")
}

application {
    mainClass.set("com.arhym.discord.ArhymDiscordBotKt")
}
