package com.opentune.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opentune.data.model.PLAYER_ART_PX
import com.opentune.data.model.Song
import com.opentune.data.model.artworkAt
import com.opentune.playback.ShuffleMode
import com.opentune.ui.components.Artwork
import com.opentune.ui.components.rememberHaptics
import com.opentune.ui.theme.AppIcons
import com.opentune.ui.theme.GraphiteColors
import com.opentune.ui.theme.graphiteBackground
import com.opentune.ui.theme.graphiteRecessed
import kotlin.math.roundToInt

/**
 * Classic matte-graphite Now Playing layout inspired by tactile click-wheel players:
 * - Tracked uppercase album header
 * - Framed rounded-square artwork in a recessed dark bezel
 * - Tactile recessed seek bar with metallic thumb
 * - Interactive circular click-wheel (Shuffle / Prev / Next / Play-Pause + center Lyrics/Queue)
 */
@Composable
fun ClickWheelPlayerPane(
    song: Song,
    isPlaying: Boolean,
    isBuffering: Boolean,
    shuffleMode: ShuffleMode,
    position: () -> Long,
    durationMs: Long,
    actions: PlayerActions,
    onOpenMenu: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val headerLabel = remember(song.albumName) {
        song.albumName?.takeIf { it.isNotBlank() }?.uppercase() ?: "NOW PLAYING"
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .graphiteBackground()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp),
    ) {
        val compact = maxHeight < 680.dp
        val wheelSize = if (compact) 206.dp else 238.dp
        val artMaxSize = if (compact) 230.dp else 286.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top Bar: <   ALBUM TITLE   ⋮
            Row(
                modifier = Modifier.fillMaxWidth().height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { haptics.tick(); actions.collapse() }) {
                    Icon(
                        imageVector = ImageVector.vectorResource(AppIcons.KeyboardArrowLeft),
                        contentDescription = "Collapse player",
                        tint = GraphiteColors.TextSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = headerLabel,
                    color = GraphiteColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 2.2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                IconButton(onClick = { haptics.tick(); onOpenMenu() }) {
                    Icon(
                        imageVector = ImageVector.vectorResource(AppIcons.MoreVert),
                        contentDescription = "More options",
                        tint = GraphiteColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.weight(0.55f))

            // Framed Rounded Square Artwork in dark recessed bezel
            var swipeAccum by remember { mutableFloatStateOf(0f) }
            Box(
                modifier = Modifier
                    .widthIn(max = artMaxSize)
                    .fillMaxWidth(0.84f)
                    .aspectRatio(1f)
                    .shadow(
                        elevation = 18.dp,
                        shape = RoundedCornerShape(24.dp),
                        ambientColor = Color.Black.copy(alpha = 0.75f),
                        spotColor = Color.Black.copy(alpha = 0.9f),
                    )
                    .graphiteRecessed(RoundedCornerShape(24.dp))
                    .padding(10.dp)
                    .pointerInput(song.videoId) {
                        detectHorizontalDragGestures(
                            onDragStart = { swipeAccum = 0f },
                            onHorizontalDrag = { _, dragAmount -> swipeAccum += dragAmount },
                            onDragEnd = {
                                when {
                                    swipeAccum < -110f -> {
                                        haptics.tick()
                                        actions.next()
                                    }
                                    swipeAccum > 110f -> {
                                        haptics.tick()
                                        actions.previous()
                                    }
                                }
                            },
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            haptics.tick()
                            onOpenLyrics()
                        },
                    ),
            ) {
                Artwork(
                    url = song.thumbnailUrl.artworkAt(PLAYER_ART_PX),
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(18.dp),
                )
            }

            Spacer(Modifier.weight(0.5f))

            // Centered Song Title & Artist
            Text(
                text = song.title,
                color = GraphiteColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .basicMarquee(iterations = Int.MAX_VALUE),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = song.artist.ifBlank { "Unknown artist" },
                color = GraphiteColors.TextSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )

            Spacer(Modifier.height(if (compact) 14.dp else 20.dp))

            // Tactile Neumorphic Seek Bar
            GraphiteSeekBar(
                position = position,
                durationMs = durationMs,
                onSeek = actions.seekTo,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            )

            Spacer(Modifier.weight(0.75f))

            // Signature Circular Click-Wheel
            ClickWheelControl(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                shuffleActive = shuffleMode != ShuffleMode.OFF,
                onTogglePlay = {
                    haptics.tick()
                    actions.togglePlay()
                },
                onNext = {
                    haptics.tick()
                    actions.next()
                },
                onPrevious = {
                    haptics.tick()
                    actions.previous()
                },
                onToggleShuffle = {
                    haptics.tick()
                    actions.toggleShuffle()
                },
                onCenterTap = {
                    haptics.tick()
                    onOpenLyrics()
                },
                onCenterLongPress = {
                    haptics.tick()
                    onOpenQueue()
                },
                modifier = Modifier.size(wheelSize),
            )

            Spacer(Modifier.weight(0.45f))
        }
    }
}

@Composable
private fun GraphiteSeekBar(
    position: () -> Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    val posMs = position().coerceAtLeast(0L)
    val safeDuration = durationMs.coerceAtLeast(1L)
    val currentFraction = if (dragging) dragFraction else (posMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val shownMs = if (dragging) (dragFraction * safeDuration).toLong() else posMs
    val remainingMs = (durationMs - shownMs).coerceAtLeast(0L)

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        onSeek((frac * safeDuration).toLong())
                    }
                }
                .pointerInput(durationMs) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragFraction = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeek((dragFraction * safeDuration).toLong())
                            dragging = false
                        },
                        onDragCancel = { dragging = false },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Recessed groove track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF111214))
                    .border(0.5.dp, Color.White.copy(alpha = 0.08f), CircleShape),
            ) {
                // Silver-graphite progress fill
                Box(
                    modifier = Modifier
                        .fillMaxWidth(currentFraction)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF5D5F66), Color(0xFF9A9CA4)),
                            ),
                        ),
                )
            }

            // Raised circular tactile knob
            val thumbSizePx = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.toPx() }
            val maxOffset = (barWidthPx - thumbSizePx).coerceAtLeast(0f)
            Box(
                modifier = Modifier
                    .offset { IntOffset((currentFraction * maxOffset).roundToInt(), 0) }
                    .size(16.dp)
                    .shadow(6.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF4C4E55), Color(0xFF28292D)),
                        ),
                    )
                    .border(
                        0.8.dp,
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Black.copy(alpha = 0.5f))),
                        CircleShape,
                    ),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatClock(shownMs),
                color = GraphiteColors.TextMuted,
                fontSize = 11.sp,
            )
            Text(
                text = if (durationMs > 0L) "-${formatClock(remainingMs)}" else "0:00",
                color = GraphiteColors.TextMuted,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun ClickWheelControl(
    isPlaying: Boolean,
    isBuffering: Boolean,
    shuffleActive: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCenterTap: () -> Unit,
    onCenterLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .shadow(
                elevation = 22.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.85f),
                spotColor = Color.Black.copy(alpha = 0.95f),
            )
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF2B2C31), Color(0xFF1E1F23), Color(0xFF17181B)),
                ),
            )
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.65f)),
                ),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Top: Shuffle
        WheelCardinalButton(
            icon = ImageVector.vectorResource(AppIcons.Shuffle),
            contentDescription = "Shuffle",
            tint = if (shuffleActive) GraphiteColors.TextPrimary else GraphiteColors.TextSecondary,
            onClick = onToggleShuffle,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp),
        )

        // Left: Previous
        WheelCardinalButton(
            icon = ImageVector.vectorResource(AppIcons.SkipPrevious),
            contentDescription = "Previous track",
            tint = GraphiteColors.TextPrimary,
            onClick = onPrevious,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 14.dp),
        )

        // Right: Next
        WheelCardinalButton(
            icon = ImageVector.vectorResource(AppIcons.SkipNext),
            contentDescription = "Next track",
            tint = GraphiteColors.TextPrimary,
            onClick = onNext,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp),
        )

        // Bottom: Play / Pause
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .size(46.dp)
                .clip(CircleShape)
                .clickable(onClick = onTogglePlay),
            contentAlignment = Alignment.Center,
        ) {
            if (isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = GraphiteColors.TextPrimary,
                )
            } else {
                Icon(
                    imageVector = ImageVector.vectorResource(
                        if (isPlaying) AppIcons.Pause else AppIcons.PlayArrow,
                    ),
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = GraphiteColors.TextPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        // Center Select Button (Tap = Lyrics, Long Press = Queue)
        Box(
            modifier = Modifier
                .fillMaxSize(0.38f)
                .shadow(
                    elevation = 6.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.7f),
                    spotColor = Color.Black.copy(alpha = 0.85f),
                )
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1A1B1E), Color(0xFF242529)),
                    ),
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.65f), Color.White.copy(alpha = 0.10f)),
                    ),
                    shape = CircleShape,
                )
                .combinedClickable(
                    onClick = onCenterTap,
                    onLongClick = onCenterLongPress,
                ),
        )
    }
}

@Composable
private fun WheelCardinalButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

private fun formatClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "$mins:${secs.toString().padStart(2, '0')}"
}
