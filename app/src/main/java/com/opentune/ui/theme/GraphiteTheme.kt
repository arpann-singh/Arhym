package com.opentune.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** True while Settings -> Appearance -> Graphite Classic is enabled. */
val LocalGraphiteTheme = compositionLocalOf { false }

object GraphiteColors {
    val BgTop = Color(0xFF28292D)
    val BgMid = Color(0xFF1D1E21)
    val BgBottom = Color(0xFF131416)

    val Surface = Color(0xFF232428)
    val SurfaceElevated = Color(0xFF2B2C31)
    val SurfacePressed = Color(0xFF191A1D)
    val SurfaceRecessed = Color(0xFF141518)

    val HighlightTop = Color(0x18FFFFFF)
    val HighlightSoft = Color(0x10FFFFFF)
    val ShadowBottom = Color(0x90000000)

    val TextPrimary = Color(0xFFF2F2F4)
    val TextSecondary = Color(0xFF9E9FA6)
    val TextMuted = Color(0xFF72737A)
    val Accent = Color(0xFFE9EAEE)
}

fun graphiteColorScheme(): ColorScheme = darkColorScheme(
    primary = GraphiteColors.Accent,
    onPrimary = Color(0xFF18191C),
    primaryContainer = GraphiteColors.SurfaceElevated,
    onPrimaryContainer = GraphiteColors.TextPrimary,
    secondary = Color(0xFFB8B9C0),
    onSecondary = Color(0xFF18191C),
    secondaryContainer = Color(0xFF292A2F),
    onSecondaryContainer = GraphiteColors.TextPrimary,
    tertiary = Color(0xFF9A9BA2),
    onTertiary = Color(0xFF18191C),
    tertiaryContainer = Color(0xFF26272B),
    onTertiaryContainer = GraphiteColors.TextPrimary,
    background = GraphiteColors.BgMid,
    onBackground = GraphiteColors.TextPrimary,
    surface = GraphiteColors.BgMid,
    onSurface = GraphiteColors.TextPrimary,
    surfaceVariant = GraphiteColors.SurfaceElevated,
    onSurfaceVariant = GraphiteColors.TextSecondary,
    surfaceDim = GraphiteColors.BgBottom,
    surfaceBright = GraphiteColors.SurfaceElevated,
    surfaceContainerLowest = GraphiteColors.SurfaceRecessed,
    surfaceContainerLow = GraphiteColors.SurfacePressed,
    surfaceContainer = GraphiteColors.Surface,
    surfaceContainerHigh = GraphiteColors.SurfaceElevated,
    surfaceContainerHighest = Color(0xFF34353B),
    outline = Color(0xFF47484F),
    outlineVariant = Color(0xFF303136),
    inverseSurface = GraphiteColors.TextPrimary,
    inverseOnSurface = GraphiteColors.BgMid,
    surfaceTint = GraphiteColors.Accent,
    scrim = Color.Black,
)

/** Matte charcoal vertical gradient matching the Graphite Classic hardware look. */
fun Modifier.graphiteBackground(): Modifier = this.background(
    Brush.verticalGradient(
        0f to GraphiteColors.BgTop,
        0.45f to GraphiteColors.BgMid,
        1f to GraphiteColors.BgBottom,
    ),
)

/** Tactile raised neumorphic card / pill surface. */
fun Modifier.graphiteEmbossed(
    shape: Shape = RoundedCornerShape(16.dp),
    elevated: Boolean = false,
): Modifier = this
    .shadow(
        elevation = if (elevated) 12.dp else 6.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = 0.65f),
        spotColor = Color.Black.copy(alpha = 0.85f),
    )
    .clip(shape)
    .background(
        Brush.verticalGradient(
            if (elevated) listOf(Color(0xFF313238), Color(0xFF24252A))
            else listOf(Color(0xFF28292E), Color(0xFF1E1F23)),
        ),
    )
    .border(
        width = 1.dp,
        brush = Brush.verticalGradient(
            listOf(GraphiteColors.HighlightTop, Color.Black.copy(alpha = 0.35f)),
        ),
        shape = shape,
    )

/** Recessed dark bezel for album frames and tracks. */
fun Modifier.graphiteRecessed(
    shape: Shape = RoundedCornerShape(20.dp),
): Modifier = this
    .clip(shape)
    .background(GraphiteColors.SurfaceRecessed)
    .border(
        width = 1.dp,
        brush = Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = 0.7f), GraphiteColors.HighlightSoft),
        ),
        shape = shape,
    )

/** Circular tactile neumorphic button (heart, download, back, menu). */
@Composable
fun GraphiteCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    elevated: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .graphiteEmbossed(CircleShape, elevated = elevated)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
