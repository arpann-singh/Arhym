package com.opentune.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import com.opentune.ui.theme.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The keyboard, as the web player takes it. The window hears a key only when nothing
 * focused used it first, so typing in the search box never plays or skips.
 */
internal object Shortcuts {
    /** Editable keyboard binding stored in desktop_shortcuts prefs. */
    data class KeyBinding(
        val keyCode: Long,
        val ctrl: Boolean = false,
        val shift: Boolean = false,
        val alt: Boolean = false,
        val meta: Boolean = false,
    ) {
        fun matches(e: KeyEvent): Boolean =
            e.key.keyCode == keyCode &&
                e.isCtrlPressed == ctrl &&
                e.isShiftPressed == shift &&
                e.isAltPressed == alt &&
                e.isMetaPressed == meta

        fun format(): String {
            val parts = buildList {
                if (ctrl) add("Ctrl")
                if (alt) add("Alt")
                if (shift) add("Shift")
                if (meta) add(if (DesktopWindow.isMac) "⌘" else "Win")
                val awtCode = (keyCode shr 32).toInt()
                val raw = runCatching { java.awt.event.KeyEvent.getKeyText(awtCode) }.getOrNull().orEmpty()
                add(raw.ifBlank { "Key" })
            }
            return parts.joinToString("+")
        }
    }

    val DEFAULT_FULLSCREEN = KeyBinding(Key.F11.keyCode)

    private val prefs by lazy {
        appContext.getSharedPreferences("desktop_shortcuts", android.content.Context.MODE_PRIVATE)
    }

    private fun loadFullscreenBinding(): KeyBinding = runCatching {
        val code = prefs.getLong("fs_key", DEFAULT_FULLSCREEN.keyCode)
        KeyBinding(
            keyCode = code,
            ctrl = prefs.getBoolean("fs_ctrl", false),
            shift = prefs.getBoolean("fs_shift", false),
            alt = prefs.getBoolean("fs_alt", false),
            meta = prefs.getBoolean("fs_meta", false),
        )
    }.getOrDefault(DEFAULT_FULLSCREEN)

    private val _fullscreenBinding = MutableStateFlow(loadFullscreenBinding())
    val fullscreenBinding: StateFlow<KeyBinding> = _fullscreenBinding.asStateFlow()

    private val _isFullscreen = MutableStateFlow(false)
    val isFullscreen: StateFlow<Boolean> = _isFullscreen.asStateFlow()

    fun setFullscreenState(fullscreen: Boolean) {
        _isFullscreen.value = fullscreen
    }

    fun setFullscreenBinding(binding: KeyBinding) {
        _fullscreenBinding.value = binding
        runCatching {
            prefs.edit()
                .putLong("fs_key", binding.keyCode)
                .putBoolean("fs_ctrl", binding.ctrl)
                .putBoolean("fs_shift", binding.shift)
                .putBoolean("fs_alt", binding.alt)
                .putBoolean("fs_meta", binding.meta)
                .apply()
        }
    }

    /** What the window itself does for a key: open a page or a panel, close the player, show help. */
    enum class Command { SEARCH, SPOTLIGHT, LYRICS, QUEUE, FULL_PLAYER, FULLSCREEN, CLOSE, HELP, SETTINGS, TOGETHER, BACK, FORWARD }

    /** Asks the window for [c], as a key would: for a button outside the pages (the top bar's room pill). */
    fun ask(c: Command) { _commands.tryEmit(c) }

    private val _commands = MutableSharedFlow<Command>(extraBufferCapacity = 8)
    val commands: SharedFlow<Command> = _commands.asSharedFlow()

    /** Counts asks to put the cursor in the search box, so an open search page takes it again. */
    private val _searchFocus = MutableStateFlow(0)
    val searchFocus: StateFlow<Int> = _searchFocus.asStateFlow()

    /** The keys and what they do, for the help dialog. */
    val help: List<Pair<String, String>>
        get() {
            val mod = if (DesktopWindow.isMac) "⌘" else "Ctrl"
            val fs = _fullscreenBinding.value.format()
            return listOf(
                "Space  or  K" to "Play or pause",
                "$mod →  or  N" to "Next song",
                "$mod ←  or  P" to "Previous song",
                "→  /  ←" to "Seek 5 seconds forward / back",
                "Shift →  /  J" to "Seek 10 seconds forward / back",
                "$mod ↑  /  +" to "Volume up",
                "$mod ↓  /  -" to "Volume down",
                (if (DesktopWindow.isMac) "⌘ [" else "Alt ←") to "Back",
                (if (DesktopWindow.isMac) "⌘ ]" else "Alt →") to "Forward",
                "$fs  or  Alt Enter" to "Toggle full screen (editable in Settings)",
                "F" to "Open or close Now Playing",
                "M" to "Mute",
                "S" to "Shuffle",
                "R" to "Repeat",
                "L" to "Lyrics",
                "Q" to "Up next",
                "/  or  $mod F" to "Search",
                "$mod ," to "Settings",
                "$mod Shift M" to "Mini player",
                "$mod A" to "Select every song in the list",
                "$mod click" to "Select a song",
                "Shift click" to "Select a run of songs",
                "Esc" to "Clear the selection, or close the full player",
                "?" to "These shortcuts",
            )
        }

    /** Universal preview-level handler that works even when inputs or overlays have focus. */
    fun handleUniversal(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        val alt = e.isAltPressed && !e.isCtrlPressed && !e.isMetaPressed
        if (_fullscreenBinding.value.matches(e) || (alt && (e.key == Key.Enter || e.key == Key.NumPadEnter))) {
            _commands.tryEmit(Command.FULLSCREEN)
            return true
        }
        return false
    }

    /** Handles [e] when it's one of the shortcuts; true when it was. */
    fun handle(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        val mod = if (DesktopWindow.isMac) e.isMetaPressed else e.isCtrlPressed
        val plain = !e.isCtrlPressed && !e.isMetaPressed && !e.isAltPressed
        val alt = e.isAltPressed && !e.isCtrlPressed && !e.isMetaPressed
        when {
            _fullscreenBinding.value.matches(e) -> _commands.tryEmit(Command.FULLSCREEN)
            e.key == Key.F11 -> _commands.tryEmit(Command.FULLSCREEN)
            alt && (e.key == Key.Enter || e.key == Key.NumPadEnter) -> _commands.tryEmit(Command.FULLSCREEN)
            e.key == Key.MediaPlayPause -> Player.toggle()
            e.key == Key.MediaNext -> Player.next()
            e.key == Key.MediaPrevious -> Player.previous()
            e.key == Key.MediaStop -> Player.pause()
            mod && e.isShiftPressed && e.key == Key.M -> MiniWindow.toggle()
            alt && e.key == Key.DirectionLeft -> _commands.tryEmit(Command.BACK)
            alt && e.key == Key.DirectionRight -> _commands.tryEmit(Command.FORWARD)
            mod && e.key == Key.LeftBracket -> _commands.tryEmit(Command.BACK)
            mod && e.key == Key.RightBracket -> _commands.tryEmit(Command.FORWARD)
            mod && e.key == Key.DirectionRight -> Player.next()
            mod && e.key == Key.DirectionLeft -> Player.previous()
            mod && e.key == Key.DirectionUp -> Player.setVolume(Player.volume.value + 0.05)
            mod && e.key == Key.DirectionDown -> Player.setVolume(Player.volume.value - 0.05)
            mod && e.key == Key.F -> search()
            mod && e.key == Key.K -> _commands.tryEmit(Command.SPOTLIGHT)
            mod && e.key == Key.Comma -> _commands.tryEmit(Command.SETTINGS)
            // The list's songs picked, as the phone's Select all; a text field takes its own Ctrl+A first.
            mod && !e.isShiftPressed && e.key == Key.A -> return Selections.selectAll()
            !plain -> return false
            e.key == Key.Escape && Selections.clearAll() -> Unit
            e.isShiftPressed && e.key == Key.DirectionRight -> Player.seekBy(10_000)
            e.isShiftPressed && e.key == Key.DirectionLeft -> Player.seekBy(-10_000)
            e.isShiftPressed && e.key == Key.Slash -> _commands.tryEmit(Command.HELP)
            e.isShiftPressed -> return false
            e.key == Key.Spacebar || e.key == Key.K -> Player.toggle()
            e.key == Key.DirectionRight -> Player.seekBy(5_000)
            e.key == Key.DirectionLeft -> Player.seekBy(-5_000)
            e.key == Key.J -> Player.seekBy(-10_000)
            e.key == Key.N -> Player.next()
            e.key == Key.P -> Player.previous()
            e.key == Key.Equals || e.key == Key.NumPadAdd -> Player.setVolume(Player.volume.value + 0.05)
            e.key == Key.Minus || e.key == Key.NumPadSubtract -> Player.setVolume(Player.volume.value - 0.05)
            e.key == Key.F -> _commands.tryEmit(Command.FULL_PLAYER)
            e.key == Key.M -> Player.toggleMute()
            e.key == Key.S -> Player.toggleShuffle()
            e.key == Key.R -> Player.cycleRepeat()
            e.key == Key.L -> _commands.tryEmit(Command.LYRICS)
            e.key == Key.Q -> _commands.tryEmit(Command.QUEUE)
            e.key == Key.Slash -> search()
            e.key == Key.Escape -> _commands.tryEmit(Command.CLOSE)
            else -> return false
        }
        return true
    }

    private fun search() {
        _searchFocus.value++
        _commands.tryEmit(Command.SEARCH)
    }
}

/**
 * The shortcuts, listed as the web player's "?" panel lists them (ShortcutsHelp.tsx): a 420px
 * card with 14px corners on the page's colour, its title in 22px bold with a round close button,
 * then each shortcut on a row of its own, hairlines between, its keys as small grey caps. It
 * fades and grows in from 0.97, as the web's does; Escape or a click outside closes it.
 */
@Composable
internal fun ShortcutsDialog(onDismiss: () -> Unit) {
    val still = stillMotion()
    val shown = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(200, easing = FastOutSlowInEasing)) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(14.dp)
        Column(
            Modifier.graphicsLayer {
                alpha = (shown.value / 0.75f).coerceAtMost(1f)
                val grow = 0.97f + 0.03f * shown.value
                scaleX = grow; scaleY = grow
            }
                .padding(16.dp)
                .widthIn(max = 420.dp).fillMaxWidth()
                .heightIn(max = 640.dp)
                .shadow(28.dp, shape, ambientColor = Color.Black.copy(alpha = 0.4f), spotColor = Color.Black.copy(alpha = 0.4f))
                .clip(shape).background(MaterialTheme.colorScheme.background)
                .semantics { contentDescription = "Keyboard shortcuts" },
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Keyboard Shortcuts", style = WebType.title2, modifier = Modifier.weight(1f).semantics { heading() })
                CircleButton(Glyph.Close, "Close", size = 30.dp, iconSize = 16.dp, ring = false, onClick = onDismiss)
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                val divider = WebInk.divider
                Shortcuts.help.forEachIndexed { i, (keys, what) ->
                    val last = i == Shortcuts.help.lastIndex
                    Row(
                        Modifier.fillMaxWidth()
                            .drawBehind { if (!last) drawLine(divider, Offset(0f, size.height), Offset(size.width, size.height), 0.5.dp.toPx()) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(what, style = WebType.body, color = WebInk.primary, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            keyCaps(keys).forEach { k ->
                                if (k == "or") Text("or", style = WebType.callout, color = WebInk.secondary, modifier = Modifier.padding(horizontal = 2.dp))
                                else Text(
                                    k, style = WebType.calloutEmph, color = WebInk.secondary, textAlign = TextAlign.Center,
                                    modifier = Modifier.widthIn(min = 24.dp).clip(RoundedCornerShape(6.dp)).background(WebInk.quaternary)
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "Ctrl →" as its keys, ["Ctrl", "→"], and "/  or  Ctrl F" as ["/", "or", "Ctrl", "F"]. */
private fun keyCaps(keys: String): List<String> = keys.split(' ').filter { it.isNotBlank() }

@Composable
internal fun FullscreenShortcutCaptureDialog(
    current: Shortcuts.KeyBinding,
    onSave: (Shortcuts.KeyBinding) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    var captured by remember { mutableStateOf(current) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .shadow(28.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.6f))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), shape)
                .padding(22.dp)
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val k = e.key
                    if (k == Key.Escape && !e.isCtrlPressed && !e.isAltPressed && !e.isShiftPressed && !e.isMetaPressed) {
                        onDismiss()
                        return@onPreviewKeyEvent true
                    }
                    val modifierOnly = k in setOf(
                        Key.CtrlLeft, Key.CtrlRight,
                        Key.ShiftLeft, Key.ShiftRight,
                        Key.AltLeft, Key.AltRight,
                        Key.MetaLeft, Key.MetaRight,
                    )
                    if (!modifierOnly) {
                        captured = Shortcuts.KeyBinding(
                            keyCode = k.keyCode,
                            ctrl = e.isCtrlPressed,
                            shift = e.isShiftPressed,
                            alt = e.isAltPressed,
                            meta = e.isMetaPressed,
                        )
                    }
                    true
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Edit Full Screen Shortcut", style = WebType.title2)
            Spacer(Modifier.height(8.dp))
            Text(
                "Press any key or combination (e.g. F11, Ctrl+Shift+F, Alt+Enter)",
                style = WebType.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(captured.format(), style = WebType.title2, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onReset) { Text("Reset (F11)") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = { onSave(captured) }) { Text("Save") }
                }
            }
        }
    }
}
