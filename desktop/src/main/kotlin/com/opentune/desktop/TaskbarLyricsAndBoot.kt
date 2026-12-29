package com.opentune.desktop

import kotlinx.coroutines.launch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.opentune.data.account.AccountStore
import com.opentune.data.lyrics.Lyrics
import com.opentune.data.lyrics.LyricsRepository
import com.opentune.data.lyrics.activeIndex
import com.opentune.data.lyrics.lyricsOffset
import com.opentune.data.model.Song
import com.opentune.data.model.artworkAt
import com.opentune.data.settings.AppSettings
import com.opentune.data.settings.GlassStyle
import com.opentune.data.settings.ThemeMode
import com.opentune.data.settings.WelcomeState
import com.opentune.ui.theme.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Resolves Subsonic/YouTube cover URLs to crisp high-resolution artwork. */
internal fun highResCover(url: String?, px: Int = 600): String? =
    com.opentune.data.subsonic.Subsonic.resolveCover(url)?.artworkAt(px)

/** Preferences and state for native Windows 11 taskbar lyrics. */
internal object TaskbarLyricsPrefs {
    private val prefs by lazy { appContext.getSharedPreferences("taskbar_lyrics", android.content.Context.MODE_PRIVATE) }
    private val _floating = MutableStateFlow(runCatching { prefs.getBoolean("floating_bar", true) }.getOrDefault(true))
    val floating: StateFlow<Boolean> = _floating.asStateFlow()

    fun toggleFloating() {
        val next = !_floating.value
        _floating.value = next
        runCatching { prefs.edit().putBoolean("floating_bar", next).apply() }
    }
}

/** Tracks the current synced lyric line for the Windows 11 taskbar title, tray tooltip, and floating pill. */
@Composable
internal fun rememberTaskbarLyric(song: Song?, playing: Boolean): String? {
    val settings by AppSettings.lyrics.collectAsState()
    var lyrics by remember(song?.videoId) { mutableStateOf<Lyrics?>(null) }
    var currentLine by remember(song?.videoId) { mutableStateOf<String?>(null) }

    val asked = song?.let { Triple(settings.ordered, settings.preferWordSynced, settings.chosen[it.videoId]) }
    LaunchedEffect(song?.videoId, asked) {
        lyrics = null
        currentLine = null
        val s = song ?: return@LaunchedEffect
        val duration = withTimeoutOrNull(15_000) {
            Player.durationOf.first { (id, ms) -> id == s.videoId && ms > 0 }.second
        } ?: 0L
        LyricsRepository.lyricsUpdates(s.videoId, s.title, s.artist, duration).collect { found ->
            lyrics = found
        }
    }

    LaunchedEffect(song?.videoId, lyrics, playing, settings.offsets) {
        val l = lyrics as? Lyrics.Synced
        if (song == null || l == null || l.lines.isEmpty()) {
            currentLine = null
            return@LaunchedEffect
        }
        val offset = lyricsOffset(settings.offsets[song.videoId], l)
        while (true) {
            val pos = (Player.positionMs() + offset).coerceAtLeast(0L)
            val idx = l.lines.activeIndex(pos)
            currentLine = if (idx in l.lines.indices) lyricDisplayText(l.lines[idx]).takeIf { it.isNotBlank() } else null
            delay(if (playing) 300L else 900L)
        }
    }
    return currentLine
}

internal fun taskbarTitle(song: Song?, lyric: String?, playing: Boolean): String = when {
    song == null -> "Arhym · Your Sound, Your Rhythm"
    playing && !lyric.isNullOrBlank() -> "♪ $lyric · Arhym"
    else -> "${song.title} — ${song.artist} · Arhym"
}

/** In-taskbar Windows 11 lyric & music-control strip (embedded directly inside the taskbar area). */
@Composable
internal fun ApplicationScope.TaskbarLyricsWindow(
    song: Song?,
    playing: Boolean,
    lyric: String?,
    onShowMain: () -> Unit,
) {
    val enabled by TaskbarLyricsPrefs.floating.collectAsState()
    if (!enabled || song == null) return
    val text = lyric?.takeIf { it.isNotBlank() } ?: "${song.title} — ${song.artist}"
    val (posX, posY, barH) = remember {
        val ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
        val full = ge.defaultScreenDevice.defaultConfiguration.bounds
        val work = ge.maximumWindowBounds
        val tbH = (full.height - (work.y + work.height)).coerceIn(38, 64).takeIf { work.height < full.height } ?: 48
        Triple(full.x + 12, full.y + full.height - tbH, tbH)
    }
    val w = 440
    val state = rememberWindowState(
        size = DpSize(w.dp, barH.dp),
        position = WindowPosition(posX.dp, posY.dp),
    )
    Window(
        onCloseRequest = TaskbarLyricsPrefs::toggleFloating,
        state = state,
        undecorated = true,
        transparent = true,
        resizable = false,
        focusable = false,
        alwaysOnTop = true,
        title = "Arhym Taskbar",
    ) {
        LaunchedEffect(Unit) {
            // Hide this helper window from Alt+Tab / extra taskbar button on Windows.
            if (WindowsFrame.isWindows) {
                runCatching {
                    val hwnd = com.sun.jna.platform.win32.WinDef.HWND(com.sun.jna.Native.getWindowPointer(window))
                    val exStyle = com.sun.jna.platform.win32.User32.INSTANCE.GetWindowLong(hwnd, com.sun.jna.platform.win32.WinUser.GWL_EXSTYLE)
                    com.sun.jna.platform.win32.User32.INSTANCE.SetWindowLong(
                        hwnd,
                        com.sun.jna.platform.win32.WinUser.GWL_EXSTYLE,
                        exStyle or 0x00000080, // WS_EX_TOOLWINDOW
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxSize()
                .padding(vertical = 4.dp, horizontal = 4.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xCC161922))
                .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                Glyph.Previous,
                contentDescription = "Previous",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(26.dp).clip(CircleShape).clickable { Player.previous() }.padding(5.dp),
            )
            Icon(
                if (playing) Glyph.Pause else Glyph.Play,
                contentDescription = if (playing) "Pause" else "Play",
                tint = Color.White,
                modifier = Modifier.size(28.dp).clip(CircleShape).background(Color(0x2EFFFFFF)).clickable { Player.toggle() }.padding(5.dp),
            )
            Icon(
                Glyph.Next,
                contentDescription = "Next",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(26.dp).clip(CircleShape).clickable { Player.next() }.padding(5.dp),
            )
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable(onClick = onShowMain).padding(horizontal = 4.dp, vertical = 2.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                AnimatedContent(
                    targetState = text,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 3 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 3 })
                    },
                    label = "taskbarLyric",
                ) { line ->
                    Text(
                        line,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private const val BOOT_MARK_VIEWPORT = 108f
private const val BOOT_SETTLE_MS = 340
private const val BOOT_HOLD_MS = 260L
private const val BOOT_DIVE_MS = 300
private const val BOOT_ZOOM = 90f
private val BOOT_MARK_PATH_DATA =
    "M49.9,28.1C49.4,28.1 49.1,28.3 48.7,28.7C48.2,29 48.7,27.7 47.4,30.1C46.1,32.4 42.4,40.1 40.8,42.9C39.3,45.7 38.9,45.9 38.1,46.9C37.3,48 36.7,48.6 35.9,49.2C35.2,49.8 34.1,50.2 33.5,50.4C32.9,50.6 32.7,50.3 32.5,50.2C32.2,50.1 32,50.1 31.8,49.7C31.6,49.3 31.3,49.2 31.2,47.9C31.1,46.6 31.3,43.1 31.2,42C31.1,40.8 30.8,41.2 30.5,41C30.2,40.9 29.8,40.7 29.4,40.9C28.9,41.1 28.7,40.7 27.7,42.1C26.8,43.5 24.7,47.6 23.7,49.2C22.6,50.7 22.3,50.7 21.5,51.4C20.7,52 19.3,52.8 18.8,53.2C18.3,53.7 18.3,53.7 18.3,54.1C18.3,54.4 18.2,54.6 18.5,55.1C18.9,55.5 19.9,56.3 20.3,56.8C20.7,57.3 20.8,57.6 21,58.2C21.2,58.8 21.4,59.3 21.5,60.5C21.5,61.7 21.3,64.6 21.3,65.6C21.4,66.7 21.5,66.3 21.6,66.5C21.8,66.8 22.1,67 22.4,67.1C22.7,67.2 23.2,67.2 23.6,67C24,66.8 24,67.2 24.7,66C25.5,64.9 27.2,61.5 28.1,60.2C29,58.8 29.3,58.4 30,58C30.7,57.5 31.6,57.4 32.1,57.4C32.6,57.3 32.8,57.6 33.1,57.8C33.4,58 33.6,58.2 33.9,58.7C34.2,59.2 34.6,59.9 34.8,60.9C35.1,61.9 35.4,62 35.3,64.7C35.2,67.5 34.5,75.1 34.4,77.5C34.4,79.8 34.7,78.5 34.9,78.9C35.2,79.2 35.4,79.5 35.9,79.6C36.5,79.6 37.5,79.6 38.1,79.3C38.8,79 38.4,80.2 39.8,77.7C41.3,75.3 45,67.4 46.7,64.5C48.3,61.6 48.8,61.3 49.6,60.4C50.5,59.4 51.1,59.1 51.6,58.8C52.1,58.5 52.3,58.5 52.6,58.5C53,58.5 53.4,58.5 53.7,58.7C54,58.8 54.3,59.1 54.5,59.5C54.8,59.8 55,60.1 55.1,60.8C55.3,61.4 55.4,62.2 55.5,63.2C55.6,64.2 55.7,64.3 55.6,66.7C55.5,69.1 54.8,75.5 54.8,77.6C54.8,79.7 55.2,79.1 55.6,79.5C56,79.8 56.8,80 57.4,79.9C58,79.9 58.5,79.6 59.1,79.2C59.6,78.7 59.3,79.8 60.7,77.3C62,74.9 65.7,67.2 67.3,64.4C68.9,61.5 69.3,61.4 70.1,60.4C70.9,59.4 71.5,58.8 72.2,58.3C72.9,57.8 74,57.4 74.5,57.2C75.1,57 75.3,57.2 75.5,57.3C75.8,57.5 76.1,57.5 76.3,57.9C76.5,58.4 76.9,58.7 76.9,60C77,61.3 76.6,64.5 76.7,65.6C76.7,66.8 77,66.5 77.3,66.7C77.7,66.9 78.3,67 78.8,66.8C79.2,66.7 79.2,67.2 80.2,65.7C81.2,64.2 83.4,59.9 84.9,57.9C86.4,56 88.4,54.8 89.2,54C90,53.2 89.6,53.5 89.7,53.1C89.8,52.8 89.9,52.4 89.6,51.9C89.3,51.4 88.3,50.8 87.9,50.3C87.5,49.7 87.2,49.3 87,48.7C86.7,48 86.6,47.5 86.5,46.3C86.4,45.2 86.5,42.6 86.4,41.7C86.4,40.8 86.2,41 86,40.8C85.8,40.6 85.6,40.4 85.3,40.4C85,40.3 84.6,40.3 84.2,40.5C83.8,40.7 83.7,40.5 83,41.6C82.3,42.7 80.8,46 80.1,47.2C79.3,48.5 79.1,48.7 78.5,49.2C77.9,49.6 77.1,49.8 76.6,49.8C76.1,49.9 75.8,49.6 75.5,49.5C75.3,49.3 75.1,49.3 74.8,48.8C74.5,48.3 74,47.4 73.7,46.3C73.4,45.3 73.2,45.3 73.1,42.6C73,39.9 73.4,32.6 73.4,30.3C73.3,28 73.1,29.1 72.7,28.8C72.4,28.4 71.9,28.1 71.3,28.1C70.7,28.1 70,28.2 69.4,28.6C68.8,28.9 68.9,28 67.7,30.3C66.4,32.5 63.3,39.3 61.8,42.1C60.3,44.9 59.6,45.8 58.7,46.9C57.8,48 57.1,48.4 56.5,48.7C56,49.1 55.8,49 55.5,49C55.1,49 54.8,48.9 54.5,48.7C54.1,48.5 53.9,48.2 53.7,47.9C53.5,47.6 53.3,47.6 53.1,46.7C53,45.9 52.6,45.6 52.5,42.9C52.5,40.1 52.9,32.4 52.9,30.1C52.9,27.8 52.7,29.3 52.5,29C52.3,28.7 52.3,28.5 51.9,28.4C51.4,28.2 50.5,28 49.9,28.1Z"

private fun bootSmooth(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private suspend fun runBootPhase(
    target: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    ms: Int,
    easing: androidx.compose.animation.core.Easing,
    onProgress: (Float) -> Unit = {},
) {
    var progress = 0f
    var last = -1L
    while (progress < 1f) {
        val t = androidx.compose.runtime.withFrameNanos { it }
        if (last >= 0) progress += (t - last).coerceAtMost(25_000_000L).toFloat() / (ms * 1_000_000f)
        last = t
        target.snapTo(easing.transform(progress.coerceAtMost(1f)))
        onProgress(target.value)
    }
    target.snapTo(1f)
}

/** Original Arhym Waveform Path Dive (GPU-only vector zoom + greeting reveal, zero DstOut lag). */
@Composable
internal fun DesktopBootReveal(onDive: (Float) -> Unit = {}, onDone: () -> Unit) {
    val settle = remember { Animatable(0f) }
    val dive = remember { Animatable(0f) }
    val report by androidx.compose.runtime.rememberUpdatedState(onDive)
    val done by androidx.compose.runtime.rememberUpdatedState(onDone)
    val account by AccountStore.account.collectAsState()
    val greetingText = remember(account?.name) {
        val hour = java.time.LocalTime.now().hour
        val base = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Late night vibes"
        }
        val firstName = account?.name?.substringBefore(' ')?.trim()?.takeIf { it.isNotBlank() }
        if (firstName != null) "$base, $firstName" else base
    }
    val gold = Color(0xFFE5B869)
    val markPath = remember { androidx.compose.ui.graphics.vector.PathParser().parsePathString(BOOT_MARK_PATH_DATA).toPath() }

    LaunchedEffect(Unit) {
        delay(80L)
        settle.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        delay(160L)
        dive.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        report(1f)
        done()
    }

    val backdropAlpha = (1f - dive.value).coerceIn(0f, 1f)
    val markScale = (0.86f + 0.14f * settle.value) * (1f + dive.value * 5.2f)
    val textAlpha = (settle.value * (1f - dive.value * 1.6f)).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = backdropAlpha }
            .background(Color(0xFF0A0608)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .size(108.dp)
                    .graphicsLayer {
                        scaleX = markScale
                        scaleY = markScale
                        alpha = (settle.value * (1f - dive.value)).coerceIn(0f, 1f)
                    },
            ) {
                val s = size.minDimension / BOOT_MARK_VIEWPORT
                scale(s, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                    drawPath(markPath, color = Color.White)
                }
            }
            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier.graphicsLayer {
                    alpha = textAlpha
                    translationY = (1f - settle.value) * 10f
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = greetingText,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "YOUR SOUND, YOUR RHYTHM",
                    color = gold.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.2.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Animated multi-step Windows setup & login wizard shown on first launch or until signed in. */
@Composable
internal fun DesktopSetupScreen(
    onOpenAccounts: () -> Unit,
    onFinished: () -> Unit,
) {
    val theme by AppSettings.theme.collectAsState()
    val ui by AppSettings.ui.collectAsState()
    val playback by AppSettings.playback.collectAsState()
    val signedIn by AccountStore.signedIn.collectAsState()
    val account by AccountStore.account.collectAsState()
    val localFolders by LocalLibraryDesktop.folders.collectAsState()
    val localSongs by LocalLibraryDesktop.songs.collectAsState()
    var step by remember { mutableStateOf(0) }
    val scheme = MaterialTheme.colorScheme
    val bgBrush = remember(scheme.primary, scheme.background) {
        Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.14f), scheme.background, scheme.background))
    }

    Box(
        Modifier.fillMaxSize().background(bgBrush),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerLow,
            tonalElevation = 4.dp,
            modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth().padding(24.dp),
        ) {
            Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        LogoMark(28.dp, scheme.onPrimaryContainer)
                    }
                    Column {
                        Text("Arhym", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Your Sound, Your Rhythm", style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                    }
                }
                Spacer(Modifier.height(16.dp))
                // Animated step progress pills
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(3) { i ->
                        val active = i == step
                        val pillW by androidx.compose.animation.core.animateDpAsState(
                            if (active) 26.dp else 8.dp,
                            tween(260, easing = FastOutSlowInEasing),
                            label = "stepDot",
                        )
                        Box(
                            Modifier
                                .height(6.dp)
                                .width(pillW)
                                .clip(CircleShape)
                                .background(if (i <= step) scheme.primary else scheme.surfaceContainerHighest),
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        val forward = targetState > initialState
                        val enterSpec = tween<Float>(280, easing = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
                        val exitSpec = tween<Float>(180, easing = FastOutSlowInEasing)
                        (fadeIn(enterSpec) + scaleIn(initialScale = if (forward) 0.96f else 1.03f, animationSpec = enterSpec)) togetherWith fadeOut(exitSpec)
                    },
                    label = "desktopSetup",
                ) { s ->
                    when (s) {
                        0 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Make Arhym yours", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Choose your theme and glass style. Everything transitions smoothly in real time.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(20.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ThemeMode.entries.forEach { mode ->
                                    val selected = theme.mode == mode
                                    Surface(
                                        onClick = { AppSettings.updateTheme { it.copy(mode = mode) } },
                                        shape = CircleShape,
                                        color = if (selected) scheme.primary else scheme.surfaceContainerHigh,
                                        contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
                                    ) {
                                        Text(mode.label, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlassStyle.entries.forEach { g ->
                                    val selected = ui.glassStyle == g
                                    Surface(
                                        onClick = { AppSettings.updateUi { it.copy(glassStyle = g) } },
                                        shape = CircleShape,
                                        color = if (selected) scheme.onSurface else scheme.surfaceContainerHigh,
                                        contentColor = if (selected) scheme.surface else scheme.onSurface,
                                    ) {
                                        Text(g.label, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                            Spacer(Modifier.height(26.dp))
                            Button(
                                onClick = { step = 1 },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("Continue", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        1 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Your music & folders", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "${localFolders.size} folder(s) · ${localSongs.size} local track(s) ready. Add folders or enable Offline Mode.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(
                                    onClick = { LocalLibraryDesktop.pickAndAddFolder() },
                                    shape = CircleShape,
                                    color = scheme.surfaceContainerHigh,
                                    contentColor = scheme.onSurface,
                                ) {
                                    Text("Add Music Folder", Modifier.padding(horizontal = 18.dp, vertical = 11.dp), style = MaterialTheme.typography.labelLarge)
                                }
                                Surface(
                                    onClick = { AppSettings.updatePlayback { it.copy(offlineMode = !playback.offlineMode) } },
                                    shape = CircleShape,
                                    color = if (playback.offlineMode) scheme.primary else scheme.surfaceContainerHigh,
                                    contentColor = if (playback.offlineMode) scheme.onPrimary else scheme.onSurface,
                                ) {
                                    Text(
                                        if (playback.offlineMode) "Offline Mode: On" else "Offline Mode: Off",
                                        Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                            Spacer(Modifier.height(26.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(
                                    onClick = { step = 0 },
                                    shape = CircleShape,
                                    color = scheme.surfaceContainerHigh,
                                    modifier = Modifier.weight(0.4f).height(48.dp),
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text("Back", style = MaterialTheme.typography.titleSmall)
                                    }
                                }
                                Button(
                                    onClick = { step = 2 },
                                    shape = CircleShape,
                                    modifier = Modifier.weight(0.6f).height(48.dp),
                                ) {
                                    Text("Next", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (signedIn) "Welcome, ${account?.name ?: "Listener"}" else if (playback.offlineMode) "Ready for Offline Listening" else "Connect your account",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                when {
                                    signedIn -> "Your playlists, liked songs, and mixes are synced and ready."
                                    playback.offlineMode -> "Offline Mode is on. Open Arhym to play your local music right away."
                                    else -> "Sign in with YouTube Music for synced playlists, or continue in Offline Mode."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(24.dp))
                            if (!signedIn && !playback.offlineMode) {
                                var signingIn by remember { mutableStateOf(false) }
                                if (signingIn) SignInWithPhone { signingIn = false }
                                Button(
                                    onClick = { signingIn = true },
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                ) {
                                    Text("Sign in with your phone", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        AppSettings.updateUi { it.copy(welcome = WelcomeState.SEEN) }
                                        onFinished()
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                ) {
                                    Text("Open Arhym", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
