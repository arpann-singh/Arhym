package com.opentune.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.opentune.ui.theme.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opentune.data.innertube.Innertube
import com.opentune.data.innertube.InnertubeParser
import com.opentune.data.model.BrowseType
import com.opentune.data.model.SearchResult
import com.opentune.data.model.ShelfItem
import com.opentune.data.model.Song
import com.opentune.ui.components.FocusRing

/** One of the few results shown while a search is being typed: a song, or something to open. */
internal sealed interface ChromeSearchHit {
    val key: String
    data class Track(val song: Song) : ChromeSearchHit { override val key get() = "s:" + song.videoId }
    data class Item(val item: ShelfItem, val kind: String?) : ChromeSearchHit { override val key get() = "i:" + (item.browseId ?: item.videoId ?: item.title) }
}

internal object ChromeSearchHits {
    /** YouTube Music's mixed search for what's typed so far, cached for 5 minutes. */
    suspend fun quick(query: String): List<ChromeSearchHit> {
        val key = "quick:${query.trim().lowercase()}"
        val rows = com.opentune.data.search.SearchEngine.getCachedResults(key)
            ?: InnertubeParser.parseSearchPage(Innertube.search(query)).rows.also {
                com.opentune.data.search.SearchEngine.putCachedResults(key, it)
            }
        return rows.mapNotNull { row ->
            when (row) {
                is SearchResult.TopTrack -> ChromeSearchHit.Track(row.song)
                is SearchResult.Track -> ChromeSearchHit.Track(row.song)
                is SearchResult.Browse -> row.item.let {
                    ChromeSearchHit.Item(
                        ShelfItem(it.title, it.subtitle, it.thumbnailUrl, null, it.browseId, it.explicit),
                        when (it.type) { BrowseType.ARTIST -> "Artist"; BrowseType.ALBUM -> null; BrowseType.PLAYLIST -> "Playlist"; BrowseType.OTHER -> null },
                    )
                }
            }
        }.distinctBy { it.key }.take(6)
    }

    /** Opens a result: a video plays, anything else opens its page. */
    fun open(item: ShelfItem, onOpenAny: (Any) -> Unit) {
        if (item.videoId != null && item.browseId == null) Pages.songOf(item)?.let { Player.playAll(listOf(it), 0) }
        else onOpenAny(item)
    }
}

/** A result's name on the page's label, for screen readers. */
internal fun Modifier.chromeLabel(label: String): Modifier = semantics { contentDescription = label }

private val ROW_SHAPE = RoundedCornerShape(8.dp)

/** The faint fill a row takes under the pointer or the keyboard: at once on, easing off. */
@Composable
private fun rowWash(source: MutableInteractionSource): Color {
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val on = hovered || focused
    val wash by animateColorAsState(ChromeInk.hover().copy(alpha = if (on) ChromeInk.hover().alpha * 1.4f else 0f), tween(if (on) 0 else 150), label = "result wash")
    return wash
}

/**
 * One of YouTube Music's suggestions for what's typed: the magnifier, the suggestion in bold,
 * and at the far right an arrow pointing up and left that puts it in the field without
 * searching, so it can be typed on from. A click on the row searches for it.
 */
@Composable
internal fun ChromeSuggestionRow(text: String, onPick: () -> Unit, onFill: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(ROW_SHAPE).background(rowWash(source)).hoverable(source)
            .clickable(interactionSource = source, indication = FocusRing(ROW_SHAPE), role = Role.Button, onClickLabel = "Search for $text", onClick = onPick)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Glyph.Search, null, tint = ChromeInk.secondary(), modifier = Modifier.size(20.dp))
        Text(
            text, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface,
            style = resultType(16, 22, FontWeight.Bold), modifier = Modifier.weight(1f).padding(start = 16.dp),
        )
        HoverIcon(Glyph.ArrowUpLeft, "Fill in “$text”", size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(8.dp), onClick = onFill)
    }
}

/** A hairline between the suggestions and the results under them. */
@Composable
internal fun ChromeSearchHairline() {
    Box(Modifier.padding(horizontal = GUTTER, vertical = 6.dp).fillMaxWidth().height(1.dp).background(ChromeInk.hairline()))
}

/** A kind's heading over its rows ("Songs", "Artists"), with Show all when there are more than the first few. */
@Composable
internal fun ChromeResultsHead(title: String, more: Boolean, open: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = GUTTER, end = GUTTER - 8.dp, top = 22.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = resultType(22, 28, FontWeight.Bold), modifier = Modifier.weight(1f).semantics { heading() })
        if (more) {
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            Text(
                if (open) "Show less" else "Show all", style = resultType(14, 18, FontWeight.Medium),
                color = if (hovered) MaterialTheme.colorScheme.onSurface else ChromeInk.secondary(),
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).hoverable(source)
                    .clickable(interactionSource = source, indication = FocusRing(RoundedCornerShape(6.dp)), role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * A result as a flat row, no card: the cover 64dp (round for an artist, 6dp corners otherwise),
 * the title in bold 17sp over a grey line; a faint fill under the pointer. [cover] can lay a
 * play button over the picture under the pointer; [trailing] sits at the far end.
 */
@Composable
private fun ChromeResultRow(
    url: String?,
    round: Boolean,
    title: String,
    subtitle: String,
    label: String,
    source: MutableInteractionSource = remember { MutableInteractionSource() },
    playable: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    pick: RowPick? = null,
    onClick: () -> Unit,
) {
    val hovered by source.collectIsHoveredAsState()
    val shade by animateFloatAsState(if (hovered && playable) 1f else 0f, tween(150), label = "result play")
    val shape = if (round) CircleShape else RoundedCornerShape(6.dp)
    val picked = pick?.picked == true
    val picking = pick?.selection?.active == true
    Row(
        Modifier.fillMaxWidth().height(80.dp).clip(ROW_SHAPE)
            .background(if (picked) keyColour().copy(alpha = 0.16f) else Color.Transparent)
            .background(rowWash(source)).hoverable(source)
            .then(pick?.capture ?: Modifier)
            .clickable(interactionSource = source, indication = FocusRing(ROW_SHAPE), role = Role.Button, onClickLabel = label) { pick?.click(onClick) ?: onClick() }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A song's box, at the row's start under the pointer and on every row while picking.
        if (pick != null) Box(Modifier.width(36.dp), contentAlignment = Alignment.CenterStart) {
            if (hovered || picking) PickBox(picked, title, onToggle = pick::toggle)
        }
        Box(Modifier.size(64.dp)) {
            Cover(url, 64.dp, shape)
            if (shade > 0f && !picking) Box(
                Modifier.size(64.dp).clip(shape).graphicsLayer { alpha = shade }.background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Glyph.Play, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
        }
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface, style = resultType(17, 22, FontWeight.Bold))
            if (subtitle.isNotBlank()) Text(
                subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ChromeInk.secondary(),
                style = resultType(14, 19), modifier = Modifier.padding(top = 2.dp),
            )
        }
        trailing?.invoke()
    }
}

/** A song found: plays with its own radio on a click (the other results aren't related to it), its menu on a right click or under ⋯. */
@Composable
internal fun ChromeSongResultRow(song: Song, songs: List<Song>, index: Int, kind: String? = null) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val queue by Player.queue.collectAsState()
    val at by Player.index.collectAsState()
    val current = queue.getOrNull(at)?.videoId == song.videoId
    val line = listOfNotNull(kind, song.artist.takeIf { it.isNotBlank() }, song.albumName?.takeIf { it.isNotBlank() && kind == null }).joinToString(" • ")
    val pick = if (index >= 0) rememberRowPick(songs, index) else null
    SongContextMenu(song) {
        ChromeResultRow(
            song.thumbnailUrl, round = false,
            title = song.title, subtitle = line, label = "Play ${song.title}",
            source = source, playable = true, pick = pick,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (current) Box(Modifier.padding(end = 12.dp)) { PlayingBars(Player.playing.collectAsState().value) }
                    Text(song.durationText.orEmpty(), color = ChromeInk.secondary(), style = resultType(14, 18), modifier = Modifier.padding(end = 4.dp))
                    Box(Modifier.width(36.dp).graphicsLayer { alpha = if (hovered) 1f else 0f }) { SongMoreButton(song, size = 32.dp) }
                }
            },
        ) { if (current) Player.toggle() else Player.startRadio(song) }
    }
}

/** An artist, album, playlist or video found; [kind] leads its grey line where the line doesn't say it already. */
@Composable
internal fun ChromeItemResultRow(item: ShelfItem, kind: String? = null, onClick: () -> Unit) {
    val round = item.browseId?.startsWith("UC") == true
    val line = item.subtitle.let { s -> if (kind != null && !s.startsWith(kind)) listOf(kind, s).filter { it.isNotBlank() }.joinToString(" • ") else s }
    ChromeResultRow(item.thumbnailUrl, round, item.title, line, label = "Open ${item.title}", playable = item.videoId != null && item.browseId == null, onClick = onClick)
}

@Composable
@Suppress("UNUSED_PARAMETER")
private fun resultType(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = Type.near(size, weight)

internal fun desktopHighlightedMatch(text: String, query: String, accent: Color) =
    androidx.compose.ui.text.buildAnnotatedString {
        val ranges = com.opentune.data.search.SearchEngine.findMatchRanges(text, query)
        if (ranges.isEmpty()) {
            append(text)
            return@buildAnnotatedString
        }
        var cursor = 0
        for (r in ranges.sortedBy { it.first }) {
            if (r.first > cursor) append(text.substring(cursor, r.first))
            if (r.last >= cursor) {
                val start = maxOf(cursor, r.first)
                val end = (r.last + 1).coerceAtMost(text.length)
                if (end > start) {
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = accent, fontWeight = FontWeight.Bold))
                    append(text.substring(start, end))
                    pop()
                }
                cursor = end
            }
        }
        if (cursor < text.length) append(text.substring(cursor))
    }

/** Universal Ctrl+K Spotlight command palette with instant local/lyrics + online hits and keyboard nav. */
@Composable
internal fun SpotlightOverlay(
    open: Boolean,
    onDismiss: () -> Unit,
    onOpenAny: (Any) -> Unit,
) {
    if (!open) return
    var query by remember { mutableStateOf("") }
    var selectedIdx by remember { mutableStateOf(0) }
    var onlineHits by remember { mutableStateOf<List<ChromeSearchHit>>(emptyList()) }
    val liked by LikedSongs.all.collectAsState()
    val localSongs by LocalLibraryDesktop.songs.collectAsState()
    val instantHits = remember(query, liked, localSongs) {
        if (query.isBlank()) emptyList()
        else {
            val likedIds = liked.mapTo(HashSet()) { it.videoId }
            com.opentune.data.search.SearchEngine.searchInstant(
                rawQuery = query,
                librarySongs = liked + localSongs,
                likedIds = likedIds,
                downloadedIds = localSongs.mapTo(HashSet()) { it.videoId },
                limit = 5,
            )
        }
    }
    androidx.compose.runtime.LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            onlineHits = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(220)
        onlineHits = runCatching { ChromeSearchHits.quick(q) }.getOrDefault(emptyList())
    }
    val combinedCount = instantHits.size + onlineHits.size
    androidx.compose.runtime.LaunchedEffect(combinedCount) {
        if (selectedIdx >= combinedCount) selectedIdx = 0
    }
    val focusReq = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(open) {
        if (open) runCatching { focusReq.requestFocus() }
    }
    val accent = MaterialTheme.colorScheme.primary
    fun triggerAt(idx: Int, playNext: Boolean, addToQueue: Boolean) {
        if (idx < instantHits.size) {
            val s = instantHits[idx].song
            when {
                playNext -> { Player.playNext(listOf(s)); Notice.show("Playing next: ${s.title}") }
                addToQueue -> { Player.addToQueue(listOf(s)); Notice.show("Added to queue: ${s.title}") }
                else -> Player.startRadio(s)
            }
            onDismiss()
        } else {
            val oIdx = idx - instantHits.size
            val hit = onlineHits.getOrNull(oIdx) ?: return
            when (hit) {
                is ChromeSearchHit.Track -> {
                    when {
                        playNext -> { Player.playNext(listOf(hit.song)); Notice.show("Playing next: ${hit.song.title}") }
                        addToQueue -> { Player.addToQueue(listOf(hit.song)); Notice.show("Added to queue: ${hit.song.title}") }
                        else -> Player.startRadio(hit.song)
                    }
                }
                is ChromeSearchHit.Item -> ChromeSearchHits.open(hit.item, onOpenAny)
            }
            onDismiss()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .padding(top = 72.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF141519),
            border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth(0.9f)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Glyph.Search, null, tint = accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                "Spotlight Search (artist:, offline:, lyrics:, or type song)…",
                                color = ChromeInk.secondary(),
                                style = Type.body,
                            )
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = query,
                            onValueChange = { query = it; selectedIdx = 0 },
                            singleLine = true,
                            textStyle = Type.body.copy(color = Color.White),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusReq)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (ev.key) {
                                        Key.Escape -> { onDismiss(); true }
                                        Key.DirectionDown -> {
                                            if (combinedCount > 0) selectedIdx = (selectedIdx + 1) % combinedCount
                                            true
                                        }
                                        Key.DirectionUp -> {
                                            if (combinedCount > 0) selectedIdx = (selectedIdx - 1 + combinedCount) % combinedCount
                                            true
                                        }
                                        Key.Enter, Key.NumPadEnter -> {
                                            if (combinedCount > 0) {
                                                triggerAt(
                                                    selectedIdx,
                                                    playNext = ev.isShiftPressed,
                                                    addToQueue = ev.isCtrlPressed || ev.isMetaPressed,
                                                )
                                                true
                                            } else false
                                        }
                                        else -> false
                                    }
                                },
                        )
                    }
                    Text("ESC", fontSize = 10.sp, color = ChromeInk.secondary(), fontWeight = FontWeight.Bold)
                }
                if (combinedCount > 0) {
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        instantHits.forEachIndexed { i, hit ->
                            val sel = i == selectedIdx
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) accent.copy(alpha = 0.22f) else Color.Transparent)
                                    .clickable { triggerAt(i, false, false) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Artwork(hit.song.thumbnailUrl, Modifier.size(36.dp), RoundedCornerShape(6.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(desktopHighlightedMatch(hit.song.title, query, accent), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White, style = Type.body)
                                    Text(hit.lyricSnippet?.let { "“$it” — ${hit.song.artist}" } ?: hit.song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ChromeInk.secondary(), style = Type.caption)
                                }
                                Text(hit.sourceTag, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                        onlineHits.forEachIndexed { oi, hit ->
                            val globalIdx = instantHits.size + oi
                            val sel = globalIdx == selectedIdx
                            val title = when (hit) {
                                is ChromeSearchHit.Track -> hit.song.title
                                is ChromeSearchHit.Item -> hit.item.title
                            }
                            val sub = when (hit) {
                                is ChromeSearchHit.Track -> hit.song.artist
                                is ChromeSearchHit.Item -> hit.item.subtitle
                            }
                            val thumb = when (hit) {
                                is ChromeSearchHit.Track -> hit.song.thumbnailUrl
                                is ChromeSearchHit.Item -> hit.item.thumbnailUrl
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) accent.copy(alpha = 0.22f) else Color.Transparent)
                                    .clickable { triggerAt(globalIdx, false, false) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Artwork(thumb, Modifier.size(36.dp), RoundedCornerShape(6.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(desktopHighlightedMatch(title, query, accent), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White, style = Type.body)
                                    Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ChromeInk.secondary(), style = Type.caption)
                                }
                                Text("YT", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ChromeInk.secondary(), modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "↑↓ Navigate  •  Enter Play  •  Shift+Enter Play Next  •  Ctrl+Enter Queue",
                        fontSize = 11.sp,
                        color = ChromeInk.secondary(),
                    )
                }
            }
        }
    }
}
