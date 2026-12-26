package com.vibex.vibes.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Single source of truth for all colors used in Vibes.
 * Every UI surface, control, text level, divider, scrim, gradient, accent,
 * and badge must reference a token from this palette instead of raw hex literals.
 */
object VibesColors {
    // ── Base Canvas & Surfaces ──────────────────────────────────────────
    val Obsidian = Color(0xFF000000)
    val DeepSurface = Color(0xFF0A0A0A)
    val ElevatedSurface = Color(0xFF141414)
    val CardSubtle = Color(0x0CFFFFFF)
    val InputSurface = Color(0x12FFFFFF)
    val SegmentedTrack = Color(0x0EFFFFFF)
    val CodeBlockSurface = Color(0x38000000)
    val InlineCodeSurface = Color(0x2BFFFFFF)
    val BadgeSurfaceSubtle = Color(0x17FFFFFF)

    // ── Interactive States (Unified across TopNavBar, Settings, Chips, Drawers) ──
    /** Active D-pad focus highlight (pure Apple ivory white). */
    val FocusBorder = Color(0xFFF5F5F7)
    /** Pure white focus background for primary buttons. */
    val FocusSurfacePure = Color(0xFFFFFFFF)
    /** Unfocused primary CTA pill button fill. */
    val ButtonPrimaryIdle = Color(0xA6E0E0E0)
    /** Canonical "selected, not focused" surface shared by all nav buttons, tabs, categories, chips, and drawer items. */
    val ControlSelected = Color(0x26FFFFFF)
    val SelectedSurface = ControlSelected
    /** Unfocused, unselected pill / circle fallback fill. */
    val ControlIdle = Color(0x16FFFFFF)
    /** Unfocused row / chip / button subtle fill. */
    val ControlIdleSubtle = Color(0x14FFFFFF)
    /** Secondary non-blur button / OSD control fill. */
    val ControlMedium = Color(0x1CFFFFFF)
    /** Highlighted secondary pill (e.g., unfocused "Ещё" or primary OSD control). */
    val ControlHighlight = Color(0x2EFFFFFF)
    /** Subtle unfocused drawer list row fill. */
    val ControlRowDim = Color(0x0FFFFFFF)
    val UpdatePillFallback = Color(0x26141414)

    // ── Text & Icon Hierarchy ───────────────────────────────────────────
    val TextPrimary = Color(0xFFF5F5F7)
    val TextEmphasis = Color(0xE6FFFFFF)
    val TextBody = Color(0xD9FFFFFF)
    val TextBodySoft = Color(0xCCFFFFFF)
    val TextChip = Color(0xB3FFFFFF)
    val TextSecondary = Color(0x99FFFFFF)
    val TextTertiary = Color(0x8AFFFFFF)
    val TextCaption = Color(0x80FFFFFF)
    val TextSubtle = Color(0x66FFFFFF)
    val TextMuted = Color(0x5CFFFFFF)
    val TextOnFocusSecondary = Color(0xFF555555)
    val RatingText = Color(0xF5FFFFFF)

    // ── Dividers, Borders, Progress & Scrollbars ────────────────────────
    val GlassBorder = Color(0x14FFFFFF)
    val GlassLight = Color(0x1AFFFFFF)
    val DividerSubtle = Color(0x12FFFFFF)
    val SubtleRim = Color(0x10FFFFFF)
    val InputFocusBorder = Color(0xCCFFFFFF)
    val QuoteBar = Color(0x4DFFFFFF)
    val TrackBackground = Color(0x26FFFFFF)
    val TrackBuffer = Color(0x55FFFFFF)
    val SeekTrackBackground = Color(0x2EFFFFFF)
    val ScrollTrack = Color(0x1FFFFFFF)
    val ScrollThumb = Color(0x99FFFFFF)

    // ── Frosted Glass, Scrims & Gradients ───────────────────────────────
    val GlassSurface = Color(0x421C1C1C)
    val GlassDrawer = Color(0xB8181818)
    val GlassPillDark = Color(0x881C1C1C)
    val FrostedCardTint = Color(0x59444444)
    val FrostedModalTint = Color(0x4D5E5E5E)
    val FrostedModalFallback = Color(0xEB222222)
    val FrostedModalScrim = Color(0xC8000000)
    val GlassOverlay = Color(0xCC060606)
    val ScrimDark = Color(0xE6000000)
    val PlayerOverlayScrim = Color(0xD9000000)
    val PlayerBottomGradMid = Color(0xB8000000)
    val PlayerBottomGradEnd = Color(0xED000000)
    val NavBarGradTop = Color(0xFA000000)
    val NavBarGradMid = Color(0xCC000000)
    val CardBadgeScrim = Color(0xC2000000)
    val CardGradMid = Color(0x40000000)
    val CardGradBottom = Color(0xE0000000)
    val BackdropTint = Color(0x4D000000)

    // ── Semantic & Brand Accents ────────────────────────────────────────
    val Emerald = Color(0xFF86EFAC)
    val Danger = Color(0xFFE57373)
    /** Translucent crimson fill for unfocused destructive action pills on dark / frosted surfaces. */
    val ButtonDangerIdle = Color(0x38DC2626)
    /** Soft light-red label/icon color for unfocused destructive action pills. */
    val ButtonDangerTextIdle = Color(0xFFFCA5A5)
    /** Solid crimson fill for focused destructive action pills (high contrast with pure white text). */
    val ButtonDangerFocused = Color(0xFFDC2626)
    val ImdbYellow = Color(0xFFF5C518)
    val BrandGlowInner = Color(0x30F5C563)
    val BrandGlowOuter = Color(0x12B45309)
    val Gold = Color(0xCCFFFFFF)
    val BlueAccent = Color(0xCCFFFFFF)

    // ── Torrent Quality Badges ──────────────────────────────────────────
    val Badge4kBg = Color(0x33F59E0B)
    val Badge4kFg = Color(0xFFFBBF24)
    val Badge4kBgFocused = Color(0xFFD97706)

    val Badge1080Bg = Color(0x333B82F6)
    val Badge1080Fg = Color(0xFF60A5FA)
    val Badge1080BgFocused = Color(0xFF2563EB)

    val Badge720Bg = Color(0x3310B981)
    val Badge720Fg = Color(0xFF34D399)
    val Badge720BgFocused = Color(0xFF059669)

    val BadgeSdBg = Color(0x22FFFFFF)
    val BadgeSdFg = Color(0xB3FFFFFF)
    val BadgeSdBgFocused = Color(0xFF52525B)

    val BadgeDvBg = Color(0x33A855F7)
    val BadgeDvFg = Color(0xFFC084FC)
    val BadgeDvBgFocused = Color(0xFF7C3AED)

    val BadgeHdrBg = Color(0x33F97316)
    val BadgeHdrFg = Color(0xFFFB923C)
    val BadgeHdrBgFocused = Color(0xFFEA580C)
}
