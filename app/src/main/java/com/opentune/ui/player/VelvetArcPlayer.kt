package com.opentune.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.opentune.data.lyrics.Lyrics
import com.opentune.data.lyrics.activeIndex
import com.opentune.data.model.PLAYER_ART_PX
import com.opentune.data.model.Song
import com.opentune.data.model.artworkAt
import com.opentune.ui.components.Artwork
import com.opentune.ui.components.rememberHaptics
import com.opentune.ui.theme.AppIcons
import com.opentune.ui.theme.VelvetColors
import com.opentune.ui.theme.velvetBackground
import com.opentune.ui.theme.velvetEmbossed
import kotlinx.coroutines.delay

/**
 * Velvet Arc Now Playing layout:
 * - Editorial uppercase Artist - Title header in warm gold with live lyric line
 * - Left vertical embossed control pill (Repeat, Next, Play/Pause, Previous, Heart)
 * - Right half-moon crimson vinyl disc with curved arc progress indicator
 * - Bottom "See all lyrics" + subtle queue/attribution pill
 */
@Composable
fun VelvetArcPlayerPane(
    song: Song,
    isPlaying: Boolean,
    isBuffering: Boolean,
    isLiked: Boolean,
    repeatMode: Int,
    reduceAnimation: Boolean,
    lyrics: Lyrics?,
    position: () -> Long,
    durationMs: Long,
    actions: PlayerActions,
    onToggleLike: () -> Unit,
    onOpenMenu: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()

    // Live lyric line updated cleanly at 300ms intervals when synced lyrics are available
    var liveLyric by remember(song.videoId) { mutableStateOf<String?>(null) }
    LaunchedEffect(song.videoId, lyrics, isPlaying) {
        val synced = lyrics as? Lyrics.Synced
        if (synced == null || synced.lines.isEmpty()) {
            liveLyric = null
            return@LaunchedEffect
        }
        while (true) {
            val pos = position().coerceAtLeast(0L)
            val idx = synced.lines.activeIndex(pos)
            liveLyric = if (idx in synced.lines.indices) synced.lines[idx].text.takeIf { it.isNotBlank() } else null
            delay(if (isPlaying) 300L else 900L)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .velvetBackground()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val compact = maxHeight < 680.dp
        val discSize = minOf(maxHeight * 0.56f, maxWidth * 0.88f).coerceIn(250.dp, 356.dp)
        val dockHeight = if (compact) 280.dp else 326.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Editorial Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp, top = if (compact) 8.dp else 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${song.artist.ifBlank { "ARTIST" }.uppercase()} -",
                            color = VelvetColors.Gold,
                            fontSize = if (compact) 19.sp else 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = song.title.uppercase(),
                            color = VelvetColors.Gold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    IconButton(onClick = { haptics.tick(); actions.collapse() }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = ImageVector.vectorResource(AppIcons.KeyboardArrowDown),
                            contentDescription = "Collapse",
                            tint = VelvetColors.Gold.copy(alpha = 0.85f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(onClick = { haptics.tick(); onOpenMenu() }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = ImageVector.vectorResource(AppIcons.MoreVert),
                            contentDescription = "Menu",
                            tint = VelvetColors.Gold.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))

                AnimatedContent(
                    targetState = liveLyric ?: (song.albumName?.takeIf { it.isNotBlank() } ?: "Your Sound, Your Rhythm"),
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                    label = "velvetLyric",
                ) { line ->
                    Text(
                        text = line,
                        color = VelvetColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Middle Asymmetric Stage: Vertical Control Dock (left) + Half-Moon Arc Disc (right)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                // Left Vertical Tactile Control Dock
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 24.dp)
                        .width(56.dp)
                        .height(dockHeight)
                        .velvetEmbossed(RoundedCornerShape(32.dp), elevated = true)
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    val repeatIcon = if (repeatMode == Player.REPEAT_MODE_ONE) AppIcons.RepeatOne else AppIcons.Repeat
                    val repeatTint = if (repeatMode != Player.REPEAT_MODE_OFF) VelvetColors.Gold else VelvetColors.Gold.copy(alpha = 0.62f)
                    DockIconButton(
                        icon = ImageVector.vectorResource(repeatIcon),
                        contentDescription = "Repeat",
                        tint = repeatTint,
                        onClick = { haptics.tick(); actions.cycleRepeat() },
                    )
                    DockIconButton(
                        icon = ImageVector.vectorResource(AppIcons.SkipNext),
                        contentDescription = "Next",
                        tint = VelvetColors.Gold,
                        onClick = { haptics.tick(); actions.next() },
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { haptics.tick(); actions.togglePlay() },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = VelvetColors.Gold,
                            )
                        } else {
                            Icon(
                                imageVector = ImageVector.vectorResource(
                                    if (isPlaying) AppIcons.Pause else AppIcons.PlayArrow,
                                ),
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = VelvetColors.Gold,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    DockIconButton(
                        icon = ImageVector.vectorResource(AppIcons.SkipPrevious),
                        contentDescription = "Previous",
                        tint = VelvetColors.Gold,
                        onClick = { haptics.tick(); actions.previous() },
                    )
                    DockIconButton(
                        icon = ImageVector.vectorResource(if (isLiked) AppIcons.Favorite else AppIcons.FavoriteBorder),
                        contentDescription = "Like",
                        tint = if (isLiked) VelvetColors.HeartRed else VelvetColors.Gold.copy(alpha = 0.85f),
                        onClick = { haptics.tick(); onToggleLike() },
                    )
                }

                // Right Oversized Half-Moon Arc Vinyl Disc
                val spinTransition = rememberInfiniteTransition(label = "velvetSpin")
                val spinAngle by spinTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 18_000, easing = LinearEasing),
                    ),
                    label = "discRotation",
                )
                var swipeAccum by remember { mutableFloatStateOf(0f) }
                val progressFrac = if (durationMs > 0L) (position().toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = discSize * 0.25f)
                        .size(discSize)
                        .shadow(26.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(CircleShape)
                        .background(Color(0xFF5A090C))
                        .pointerInput(song.videoId) {
                            detectHorizontalDragGestures(
                                onDragStart = { swipeAccum = 0f },
                                onHorizontalDrag = { _, dragAmount -> swipeAccum += dragAmount },
                                onDragEnd = {
                                    when {
                                        swipeAccum < -100f -> { haptics.tick(); actions.next() }
                                        swipeAccum > 100f -> { haptics.tick(); actions.previous() }
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // Curved Arc Progress Indicator on the upper-left/top rim
                    Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                        val stroke = 4.dp.toPx()
                        val arcSize = Size(size.width - stroke, size.height - stroke)
                        val topLeft = Offset(stroke / 2f, stroke / 2f)
                        // Subtle track arc
                        drawArc(
                            color = Color.White.copy(alpha = 0.14f),
                            startAngle = 195f,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        // Active white arc progress
                        drawArc(
                            color = Color.White,
                            startAngle = 195f,
                            sweepAngle = 110f * progressFrac.coerceAtLeast(0.08f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }

                    // Rotating circular album artwork inside the crimson bezel
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp)
                            .graphicsLayer {
                                if (isPlaying && !reduceAnimation) rotationZ = spinAngle
                            }
                            .shadow(14.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                            .clip(CircleShape),
                    ) {
                        Artwork(
                            url = song.thumbnailUrl.artworkAt(PLAYER_ART_PX),
                            modifier = Modifier.fillMaxSize(),
                            shape = CircleShape,
                        )
                    }
                }
            }

            // Bottom Footer: ^ See all lyrics + Attribution/Queue pill
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (compact) 12.dp else 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { haptics.tick(); onOpenLyrics() },
                        )
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(AppIcons.KeyboardArrowUp),
                        contentDescription = null,
                        tint = VelvetColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "See all lyrics",
                        color = VelvetColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .velvetEmbossed(RoundedCornerShape(999.dp), elevated = false)
                        .clickable { haptics.tick(); onOpenQueue() }
                        .padding(horizontal = 22.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "Arhym · ${song.albumName?.takeIf { it.isNotBlank() } ?: "Up Next"}",
                        color = VelvetColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DockIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(42.dp)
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
