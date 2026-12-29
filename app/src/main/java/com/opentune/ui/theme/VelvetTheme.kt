package com.opentune.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** True while Settings -> Appearance -> Velvet Arc is enabled. */
val LocalVelvetTheme = compositionLocalOf { false }

object VelvetColors {
    val BgTop = Color(0xFF4F070B)
    val BgMid = Color(0xFF3C0407)
    val BgBottom = Color(0xFF270204)

    val Surface = Color(0xFF4B070B)
    val SurfaceElevated = Color(0xFF5C0A0F)
    val SurfacePressed = Color(0xFF340406)

    val Gold = Color(0xFFF7B928)
    val GoldSoft = Color(0xFFE0A94A)
    val HeartRed = Color(0xFFFF2A2A)
    val TextPrimary = Color(0xFFFFF4EA)
    val TextSecondary = Color(0xFFE2B4AE)
    val HighlightTop = Color(0x22FFD580)
}

fun velvetColorScheme(): ColorScheme = darkColorScheme(
    primary = VelvetColors.Gold,
    onPrimary = Color(0xFF2B0304),
    primaryContainer = VelvetColors.SurfaceElevated,
    onPrimaryContainer = VelvetColors.TextPrimary,
    secondary = VelvetColors.GoldSoft,
    onSecondary = Color(0xFF2B0304),
    secondaryContainer = Color(0xFF54090D),
    onSecondaryContainer = VelvetColors.TextPrimary,
    tertiary = Color(0xFFFF6E6E),
    onTertiary = Color(0xFF2B0304),
    tertiaryContainer = Color(0xFF4E080B),
    onTertiaryContainer = VelvetColors.TextPrimary,
    background = VelvetColors.BgMid,
    onBackground = VelvetColors.TextPrimary,
    surface = VelvetColors.BgMid,
    onSurface = VelvetColors.TextPrimary,
    surfaceVariant = VelvetColors.SurfaceElevated,
    onSurfaceVariant = VelvetColors.TextSecondary,
    surfaceDim = VelvetColors.BgBottom,
    surfaceBright = VelvetColors.SurfaceElevated,
    surfaceContainerLowest = VelvetColors.SurfacePressed,
    surfaceContainerLow = Color(0xFF430609),
    surfaceContainer = VelvetColors.Surface,
    surfaceContainerHigh = VelvetColors.SurfaceElevated,
    surfaceContainerHighest = Color(0xFF6B0D13),
    outline = Color(0xFF8B2E32),
    outlineVariant = Color(0xFF63171B),
    inverseSurface = VelvetColors.TextPrimary,
    inverseOnSurface = VelvetColors.BgMid,
    surfaceTint = VelvetColors.Gold,
    scrim = Color.Black,
)

fun Modifier.velvetBackground(): Modifier = this.background(
    Brush.verticalGradient(
        0f to VelvetColors.BgTop,
        0.5f to VelvetColors.BgMid,
        1f to VelvetColors.BgBottom,
    ),
)

fun Modifier.velvetEmbossed(
    shape: Shape = RoundedCornerShape(18.dp),
    elevated: Boolean = false,
): Modifier = this
    .shadow(
        elevation = if (elevated) 14.dp else 8.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = 0.6f),
        spotColor = Color.Black.copy(alpha = 0.8f),
    )
    .clip(shape)
    .background(
        Brush.verticalGradient(
            if (elevated) listOf(Color(0xFF610B10), Color(0xFF450609))
            else listOf(Color(0xFF53080C), Color(0xFF3E0507)),
        ),
    )
    .border(
        width = 1.dp,
        brush = Brush.verticalGradient(
            listOf(VelvetColors.HighlightTop, Color.Black.copy(alpha = 0.45f)),
        ),
        shape = shape,
    )
