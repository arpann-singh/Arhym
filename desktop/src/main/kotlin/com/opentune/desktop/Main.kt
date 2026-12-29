package com.opentune.desktop

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.opentune.data.Http
import com.opentune.data.settings.AppSettings
import com.opentune.data.subsonic.Subsonic
import java.io.File

/** Where the desktop keeps what it saves: ~/.Arhym, read through the shared code's Context. */
internal val appContext by lazy { android.content.Context(File(System.getProperty("user.home"), ".Arhym")) }

fun main(args: Array<String>) {
    if ("--self-check" in args) return selfCheck()
    // Library logs to desktop.log, set before any library asks for its logger.
    Logging.install()
    // One Arhym at a time: a second start hands its link to the first and goes.
    val instance = SingleInstance(File(System.getProperty("user.home"), ".Arhym")) { passed ->
        if (passed.map(DeepLinks::open).none { it }) DesktopWindow.bringToFront()
    }
    if (!instance.claim()) {
        // The first may be a moment from listening, if it's only just started.
        repeat(4) { if (instance.handOff(args.toList())) kotlin.system.exitProcess(0); Thread.sleep(120) }
        System.err.println("Arhym is already running and didn't answer.")
        kotlin.system.exitProcess(0)
    }
    CrashLog.install()
    CrashLog.startDiagnostics()
    // Before anything is drawn: a renderer that failed to start last time is passed over.
    WindowsFrame.chooseRenderer()
    // Minimal core state needed before the window opens.
    SecretVault.start()
    AppSettings.init(appContext)
    com.opentune.i18n.Tr.init(appContext)
    Runtime.getRuntime().addShutdownHook(Thread { AppSettings.flush() })
    com.opentune.data.account.AccountStore.init(appContext, object : com.opentune.data.SecretSealer {
        override fun seal(plain: String) = plain
        override fun open(sealed: String) = sealed
        override fun forget() {}
    })
    // Warm up heavy subsystems in parallel daemon threads so the window opens immediately with zero stall.
    val bgCounter = java.util.concurrent.atomic.AtomicInteger(1)
    val bgPool = java.util.concurrent.Executors.newFixedThreadPool(4) { r ->
        Thread(r, "arhym-bg-init-${bgCounter.getAndIncrement()}").apply { isDaemon = true }
    }
    bgPool.submit {
        runCatching { org.jetbrains.skia.FontMgr.default.let { it.familiesCount; it.matchFamilyStyle(null, org.jetbrains.skia.FontStyle.NORMAL) } }
        DeepLinks.listenOnMac()
        args.forEach { DeepLinks.open(it) }
        runCatching { DeepLinks.register() }
    }
    bgPool.submit {
        com.opentune.data.lyrics.LyricsDisk.init(appContext)
        LocalLibraryDesktop.start()
        Subsonic.init(appContext)
        com.opentune.data.lyrics.LyricsTranslator.init(appContext)
    }
    bgPool.submit {
        com.opentune.data.tips.Tips.init(appContext)
        com.opentune.data.config.RemoteConfig.init(appContext)
        com.opentune.data.config.HomeDismissals.init(appContext)
        AccountLibrary.start()
        Updates.start()
        DesktopUsage.start()
    }
    bgPool.submit {
        MediaControls.start()
        com.opentune.data.together.Together.init(appContext)
        com.opentune.data.together.Together.attach(DesktopRoomPlayer)
        Player.intercept = com.opentune.data.together.Together::intercept
        DesktopConnect.start()
        LastFmDesktop.start()
        Ffmpeg.available
    }
    bgPool.shutdown()
    Runtime.getRuntime().addShutdownHook(Thread {
        MediaControls.stop()
        DesktopConnect.stop(waitForLeave = true)
        instance.release()
    })
    // Covers on the same HTTP client as everything else, with bounded memory/disk caches.
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { Http.client })) }
            .memoryCache { coil3.memory.MemoryCache.Builder().maxSizeBytes(128L * 1024 * 1024).build() }
            .diskCache {
                coil3.disk.DiskCache.Builder()
                    .directory(okio.Path.Companion.run { appContext.cacheDir.resolve("image_cache").toOkioPath() })
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .build()
    }
    application {
        // Closing the window keeps the music going in the tray, as BitChord's desktop does,
        // when the tray is there and the setting is on; the tray's Quit ends it.
        var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
        var bootTrigger by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val inTray by TrayPrefs.keepPlaying.collectAsState()
        val trayed = inTray && TrayPrefs.supported
        val queue by Player.queue.collectAsState()
        val index by Player.index.collectAsState()
        val playing by Player.playing.collectAsState()
        val currentSong = queue.getOrNull(index)
        // With play-in-background enabled or the mini player open, closing the window hides it to the tray instead of exiting.
        val close: () -> Unit = { if (trayed || MiniWindow.open.value) shown = false else exitApplication() }
        val showAndBoot: () -> Unit = {
            if (!shown) bootTrigger++
            shown = true
        }
        DesktopWindow.show = showAndBoot
        if (TrayPrefs.supported) TrayMenu(onShow = showAndBoot, onQuit = ::exitApplication)
        // An error inside the window (Compose's own layout has a bug in this version that throws
        // "LayoutNode … not found in RectList" now and then) is written to crash.log and the window
        // carries on drawing from the next frame, instead of closing the app. Only a flood of them
        // still ends it, with the error shown, so a window that can't draw at all doesn't sit there.
        @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.window.LocalWindowExceptionHandlerFactory provides CrashLog.windowHandler,
            androidx.compose.ui.platform.LocalLayoutDirection provides
                if (com.opentune.i18n.Tr.isRtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
        ) {
        val windowState = rememberWindowState(size = DpSize(1180.dp, 760.dp))
        var borderlessFullscreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
        var savedBounds by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<java.awt.Rectangle?>(null) }
        fun applyBorderlessFullscreen(fullscreen: Boolean) {
            val w = DesktopWindow.window ?: return
            if (fullscreen) {
                if (!borderlessFullscreen) savedBounds = w.bounds
                val gcBounds = w.graphicsConfiguration?.bounds
                    ?: java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds
                w.extendedState = java.awt.Frame.NORMAL
                w.bounds = gcBounds
            } else {
                val screenBounds = w.graphicsConfiguration?.bounds
                    ?: java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds
                val restore = savedBounds ?: java.awt.Rectangle(
                    screenBounds.x + ((screenBounds.width - 1180) / 2).coerceAtLeast(40),
                    screenBounds.y + ((screenBounds.height - 760) / 2).coerceAtLeast(40),
                    1180,
                    760,
                )
                w.bounds = restore
            }
            borderlessFullscreen = fullscreen
            Shortcuts.setFullscreenState(fullscreen)
        }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            Shortcuts.commands.collect { c ->
                if (c == Shortcuts.Command.FULLSCREEN) {
                    applyBorderlessFullscreen(!borderlessFullscreen)
                } else if (c == Shortcuts.Command.CLOSE && borderlessFullscreen) {
                    applyBorderlessFullscreen(false)
                }
            }
        }
        Window(
            onCloseRequest = close,
            visible = shown,
            onKeyEvent = Shortcuts::handle,
            title = if (currentSong != null) "${currentSong.title} · ${currentSong.artist} — Arhym 2.1" else "Arhym 2.1",
            icon = rememberLogo(Logo.APP),
            state = windowState,
            // On Windows the app draws its own title bar (see WindowsFrame), and on Windows 11 the
            // window is see-through for Mica or Acrylic to show. Both are fixed when it's made.
            undecorated = WindowsFrame.drawn,
            transparent = WindowsFrame.transparent,
        ) {
            // On Linux a tiling compositor (Niri, Sway, Hyprland) sizes the window to its tile, often a
            // half or a third of the screen; a larger minimum left the app overflowing its tile (#140).
            // The layout holds down to 480 wide (the sidebar folds to a rail).
            window.minimumSize = if (System.getProperty("os.name").orEmpty().startsWith("Linux")) java.awt.Dimension(480, 480) else java.awt.Dimension(760, 520)
            // Which of Skia's renderers this window drew with (DirectX, OpenGL, Metal or software), for the log.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                val api = runCatching { window.renderApi }.getOrNull()
                CrashLog.note("Renderer: $api")
                WindowsFrame.drew(api?.name)
            }
            DesktopWindow.style(window)
            DesktopWindow.window = window
            androidx.compose.runtime.LaunchedEffect(Unit) {
                if (borderlessFullscreen) applyBorderlessFullscreen(true)
            }
            DesktopWindow.close = close
            LocalLibraryDesktop.attachDropTarget(window)
            if (WindowsFrame.drawn) androidx.compose.runtime.LaunchedEffect(Unit) {
                // The handle exists once the window is on screen.
                repeat(20) {
                    if (window.isDisplayable && window.windowHandle != 0L && WindowsFrame.install(window.windowHandle)) return@LaunchedEffect
                    kotlinx.coroutines.delay(100)
                }
            }
            androidx.compose.runtime.DisposableEffect(window) {
                val listener = object : java.awt.event.WindowAdapter() {
                    override fun windowDeiconified(e: java.awt.event.WindowEvent?) {
                        bootTrigger++
                    }
                }
                window.addWindowListener(listener)
                onDispose { window.removeWindowListener(listener) }
            }
            DesktopApp(bootTrigger = bootTrigger)
        }
        // The mini player, a window of its own while it's open (see MiniWindow).
        MiniPlayerWindow(appShown = shown, keepsRunning = trayed, showApp = showAndBoot)
        }
    }
}

/**
 * `Arhym --self-check`: loads what the installer must carry (FFmpeg,
 * GraalJS, SQLite), prints what it found and exits, failing if any is
 * missing. For checking a packaged build, where the trimmed Java runtime
 * could be short of a module the tests' full one has.
 */
private fun selfCheck() {
    val checks = listOf(
        "FFmpeg" to { check(Ffmpeg.available) { "didn't load" }; "loaded" },
        "GraalJS" to {
            val got = org.schabi.newpipe.extractor.utils.JavaScript.run("var f = (a) => a?.at(-1) ?? 'x';", "f", "abc")
            check(got == "c") { "got $got" }
            "ran"
        },
        "SQLite" to { "${Library.playlists.value.size} playlists, ${Library.liked.value.size} liked" },
        // The sound output built for this system, loaded from inside the app.
        "Native audio" to {
            check(NativeAudio.available) { "otaudio didn't load" }
            "miniaudio on ${NativeAudio.backend}, ${NativeAudio.devices().size} output(s)"
        },
        // The system's media controls: otmedia on Windows and macOS, the D-Bus library on Linux.
        "Media controls" to {
            if (com.sun.jna.Platform.isLinux()) {
                // With a session bus, a real connection: the transport is found by ServiceLoader, which a trimmed runtime can lose.
                if (System.getenv("DBUS_SESSION_BUS_ADDRESS").isNullOrBlank()) "MPRIS ready (no session bus here)"
                else org.freedesktop.dbus.connections.impl.DBusConnectionBuilder.forSessionBus().withShared(false).build().use { "MPRIS connected to the session bus" }
            } else {
                com.sun.jna.Native.load("otmedia", OtMedia::class.java)
                "otmedia loaded"
            }
        },
        // AES-GCM and the JNA platform classes on the trimmed runtime, with a key in memory only:
        // this computer's keyring is left alone.
        "Vault" to {
            val dir = java.nio.file.Files.createTempDirectory("Arhym-check").toFile()
            try {
                SecretVault.start(dir, InMemoryKeys())
                val file = File(dir, "lastfm.json")
                SecretVault.write(file, "check")
                check(SecretVault.isSealed(file) && SecretVault.read(file) == "check") { "didn't seal and open" }
                check(KeyBackend.forThisSystem(dir) != null || !(com.sun.jna.Platform.isWindows() || com.sun.jna.Platform.isMac() || com.sun.jna.Platform.isLinux())) { "no keyring backend" }
                "sealed and opened"
            } finally {
                dir.deleteRecursively()
            }
        },
    )
    var failed = false
    for ((name, run) in checks) {
        val result = runCatching(run)
        println("$name: " + result.fold({ "ok, $it" }, { failed = true; "FAILED, $it" }))
    }
    kotlin.system.exitProcess(if (failed) 1 else 0)
}

/**
 * What took the app down, kept in ~/.opentune/crash.log: the error, where it was thrown, the
 * version, the system and the memory in use, so a crash on someone's computer can be read
 * afterwards. A crash in native code (Skia, the audio) is written by Java itself, as
 * hs_err_pid….log in the folder the app was started from.
 */
internal object CrashLog {
    private val file = File(File(System.getProperty("user.home"), ".Arhym"), "crash.log")

    fun install() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            write(thread, error)
            before?.uncaughtException(thread, error)
        }
    }

    private val logFile = File(File(System.getProperty("user.home"), ".Arhym"), "desktop.log")
    @Volatile private var log: java.io.PrintStream? = null

    /** A line in desktop.log, with the time. */
    fun note(line: String) {
        val out = log ?: return
        synchronized(out) { out.println("${java.time.LocalTime.now().withNano(0)} $line"); out.flush() }
    }

    /**
     * What the app does while it runs, in ~/.opentune/desktop.log (the run before kept as
     * desktop.log.1): everything it prints, the system and the renderer at the start, the memory
     * every ten seconds, and, whenever the window's thread stops answering for two seconds, what
     * it's stuck doing. A freeze that ends with Windows closing the app leaves no crash report of
     * its own; this says where it was.
     */
    fun startDiagnostics() = runCatching {
        logFile.parentFile.mkdirs()
        if (logFile.exists()) logFile.copyTo(File(logFile.parentFile, "desktop.log.1"), overwrite = true)
        val file = java.io.PrintStream(java.io.FileOutputStream(logFile, false), true, "UTF-8")
        log = file
        // What the app prints goes to the console as before and to the log.
        System.setOut(Tee(System.out, file))
        System.setErr(Tee(System.err, file))
        val rt = Runtime.getRuntime()
        note("Arhym ${System.getProperty("jpackage.app-version") ?: "dev"} on ${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")}), Java ${System.getProperty("java.version")}, ${rt.availableProcessors()} cores, up to ${rt.maxMemory() / 1_048_576} MB")
        Thread({
            var tick = 0
            var stuckSince = 0L
            var reportedAt = 0L
            val answered = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())
            while (true) {
                Thread.sleep(500)
                val now = System.currentTimeMillis()
                java.awt.EventQueue.invokeLater { answered.set(System.currentTimeMillis()) }
                val waited = now - answered.get()
                if (waited > 2_000) {
                    if (stuckSince == 0L) stuckSince = now
                    // Once at two seconds, then every five while it lasts: where it is may move.
                    if (now - reportedAt > 5_000) {
                        reportedAt = now
                        val edt = Thread.getAllStackTraces().entries.firstOrNull { it.key.name.startsWith("AWT-EventQueue") }
                        note("The window has not answered for ${waited / 1000.0} s. Memory ${(rt.totalMemory() - rt.freeMemory()) / 1_048_576} of ${rt.maxMemory() / 1_048_576} MB. It is in:")
                        edt?.value?.take(40)?.forEach { note("    at $it") }
                    }
                } else if (stuckSince != 0L) {
                    note("The window answered again after ${(now - stuckSince) / 1000.0} s.")
                    stuckSince = 0L; reportedAt = 0L
                }
                if (++tick % 20 == 0) note("Memory ${(rt.totalMemory() - rt.freeMemory()) / 1_048_576} of ${rt.maxMemory() / 1_048_576} MB")
            }
        }, "Arhym-watchdog").apply { isDaemon = true; start() }
    }

    /** Writes to both streams. */
    private class Tee(private val a: java.io.PrintStream, private val b: java.io.PrintStream) : java.io.PrintStream(a, true) {
        override fun write(buf: ByteArray, off: Int, len: Int) { a.write(buf, off, len); runCatching { b.write(buf, off, len); b.flush() } }
        override fun write(c: Int) { a.write(c); runCatching { b.write(c) } }
        override fun flush() { a.flush(); runCatching { b.flush() } }
    }

    /** Times of the window's recent errors, for telling one now and then from a flood. */
    private val recent = java.util.ArrayDeque<Long>()

    /**
     * The window's own errors: written down and let go while they're rare; past [FLOOD] in ten
     * seconds, the window can't be drawing, so Compose's own handling (an error box, then closing) takes over.
     */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    val windowHandler = androidx.compose.ui.window.WindowExceptionHandlerFactory { window ->
        androidx.compose.ui.window.WindowExceptionHandler { error ->
            write(Thread.currentThread(), error)
            val now = System.currentTimeMillis()
            val flood = synchronized(recent) {
                recent.addLast(now)
                while (recent.isNotEmpty() && now - recent.peekFirst() > 10_000) recent.pollFirst()
                recent.size > FLOOD
            }
            if (flood) androidx.compose.ui.window.DefaultWindowExceptionHandlerFactory.exceptionHandler(window).onException(error)
        }
    }

    private const val FLOOD = 30

    private fun write(thread: Thread, error: Throwable) = runCatching {
        file.parentFile.mkdirs()
        // The newest at the end, the file kept small.
        if (file.length() > 512 * 1024) file.writeText("")
        val rt = Runtime.getRuntime()
        val text = buildString {
            appendLine("---- ${java.time.ZonedDateTime.now()} ----")
            appendLine("Arhym ${System.getProperty("jpackage.app-version") ?: "dev"} on ${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")}), Java ${System.getProperty("java.version")}")
            appendLine("Memory: ${(rt.totalMemory() - rt.freeMemory()) / 1_048_576} MB used of ${rt.maxMemory() / 1_048_576} MB")
            appendLine("Thread: ${thread.name}")
            appendLine(error.stackTraceToString())
        }
        file.appendText(text)
        note("Error on ${thread.name}, written to crash.log: $error")
    }
}
