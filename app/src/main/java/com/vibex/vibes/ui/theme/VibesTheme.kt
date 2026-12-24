package com.vibex.vibes.ui.theme

import androidx.compose.foundation.layout.offset
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.vibex.vibes.R

/**
 * Airy, geometric, Apple TV+ / Google-Sans–inspired monochrome cinema theme using Manrope.
 */
object VibesColors {
    val Obsidian = Color(0xFF000000)
    val DeepSurface = Color(0xFF0A0A0A)
    val ElevatedSurface = Color(0xFF141414)
    val SelectedSurface = Color(0x28FFFFFF)   // Frosted white alpha
    val SegmentedTrack = Color(0x0EFFFFFF)    // Whisper-light translucent track
    val GlassOverlay = Color(0xCC060606)
    val GlassLight = Color(0x1AFFFFFF)
    val GlassBorder = Color(0x14FFFFFF)       // Hairline dividers ONLY, never on buttons
    val SubtleRim = Color(0x10FFFFFF)
    val FocusBorder = Color(0xFFF5F5F7)       // Pure Apple ivory white
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0x99FFFFFF)     // 60% white
    val TextMuted = Color(0x5CFFFFFF)         // 36% white
    val Gold = Color(0xCCFFFFFF)              // Monochrome platinum (no yellow noise)
    val Emerald = Color(0xFF86EFAC)           // Muted sage for tiny 5dp status dot only
    val BlueAccent = Color(0xCCFFFFFF)        // Monochrome platinum
    val Danger = Color(0xFFE57373)
    val ScrimDark = Color(0xE6000000)
}

val VibesFontFamily = FontFamily(
    Font(R.font.manrope_light, FontWeight.Light),
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold)
)

@OptIn(ExperimentalTvMaterial3Api::class)
private val VibesColorScheme = darkColorScheme(
    primary = VibesColors.TextPrimary,
    onPrimary = VibesColors.Obsidian,
    secondary = VibesColors.SelectedSurface,
    onSecondary = VibesColors.TextPrimary,
    background = VibesColors.Obsidian,
    onBackground = VibesColors.TextPrimary,
    surface = VibesColors.DeepSurface,
    onSurface = VibesColors.TextPrimary,
    surfaceVariant = VibesColors.ElevatedSurface,
    onSurfaceVariant = VibesColors.TextSecondary,
    border = VibesColors.GlassBorder
)

private val VibesPlatformTextStyle = PlatformTextStyle(includeFontPadding = false)
private val VibesLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.Both
)

/** Controls whether rating badges and header ratings are shown across the app. */
val LocalShowRatings = compositionLocalOf { true }

/** Compensates for Manrope's asymmetric ascent/descent metrics (2132/-600) inside single-line buttons/pills. */
fun Modifier.opticalButtonText(): Modifier = this.offset(y = (-1.2).dp)

@OptIn(ExperimentalTvMaterial3Api::class)
private val VibesTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = VibesFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp,
        color = VibesColors.TextPrimary,
        platformStyle = VibesPlatformTextStyle,
        lineHeightStyle = VibesLineHeightStyle
    ),
    displayMedium = TextStyle(
        fontFamily = VibesFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
        color = VibesColors.TextPrimary,
        platformStyle = VibesPlatformTextStyle,
        lineHeightStyle = VibesLineHeightStyle
    ),
    headlineLarge = TextStyle(
        fontFamily = VibesFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = VibesColors.TextPrimary,
        platformStyle = VibesPlatformTextStyle,
        lineHeightStyle = VibesLineHeightStyle
    ),
    headlineSmall = TextStyle(
        fontFamily = VibesFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = VibesColors.TextPrimary,
        platformStyle = VibesPlatformTextStyle,
        lineHeightStyle = VibesLineHeightStyle
    ),
    titleMedium = TextStyle(
        fontFamily = VibesFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = VibesColors.TextPrimary,
        platformStyle = VibesPlatformTextStyle,
        lineHeightStyle = VibesLineHeightStyle
    ),
    bodyLarge = TextStyle(
        fontFamily = VibesFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
        color = VibesColors.TextSecondary,
        platformStyle = VibesPlatformTextStyle,
        lineHeightStyle = VibesLineHeightStyle
    ),
    bodyMedium = TextStyle(
        fontFamily = VibesFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        color = VibesColors.TextSecondary,
        platformStyle = VibesPlatformTextStyle,
        lineHeightStyle = VibesLineHeightStyle
    ),
    labelLarge = TextStyle(
        fontFamily = VibesFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
        color = VibesColors.TextPrimary,
        platformStyle = VibesPlatformTextStyle,
        lineHeightStyle = VibesLineHeightStyle
    ),
    labelMedium = TextStyle(
        fontFamily = VibesFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        color = VibesColors.TextSecondary,
        platformStyle = VibesPlatformTextStyle,
        lineHeightStyle = VibesLineHeightStyle
    )
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun VibesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VibesColorScheme,
        typography = VibesTypography
    ) {
        CompositionLocalProvider(
            LocalTextStyle provides TextStyle(
                fontFamily = VibesFontFamily,
                fontWeight = FontWeight.Normal,
                color = VibesColors.TextPrimary,
                platformStyle = VibesPlatformTextStyle,
                lineHeightStyle = VibesLineHeightStyle
            ),
            content = content
        )
    }
}
