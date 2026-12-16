package com.zirakusa.stone.nativeapp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

object StonePalette {
    /** Depth by tone: background < Surface (cards) < Border (edges, pressed states). */
    var Background by mutableStateOf(Color(0xFF2B2620))
    var Surface by mutableStateOf(Color(0xFF362F27))
    /**
     * The one accent ("dorado" by default, the mascot's headphones); follows Personalizado > color de
     * acento. Active tabs, active icons, selection and progress all use it: there is no second accent.
     */
    var Yellow by mutableStateOf(Color(0xFFC5A65C))
    /** Text and icons drawn on top of the accent. */
    val OnAccent = Color(0xFF0A0A0E)
    /** Destructive actions ("Vaciar", "Eliminar para siempre"): soft red text and pills. */
    val Danger = Color(0xFFEF4444)
    /** Filled destructive button; darker so white text keeps its contrast. */
    val DangerStrong = Color(0xFFDC2626)
    /** Flame behind the jet that flies over Play when skipping songs (it is fire, not an accent). */
    val Afterburner = Color(0xFFFF9124)
    /** Text and icon colours chosen in Personalizado. */
    var Text by mutableStateOf(Color.White)
    var IconTint by mutableStateOf(Color.White)
    var Chip by mutableStateOf(Color(0xFF3A332A))
    var Border by mutableStateOf(Color(0xFF4A4136))
    val Secondary = Color(0xFFA0A0A5)
    val Muted = Color(0xFF8B8B92)
    val Hint = Color(0xFF6B6B72)
    val EmptyIcon = Color(0xFF2A2A35)
    val Purple = Color(0xFF3A2674)
    val Cover = Color(0xFF1C1A24)
    val SongSubtitle = Color(0xFFAEA7B8)
    /** Small "LETRAS" badge: translucent, no outline. */
    val Badge = Color(0x1FFFFFFF)
    /** Accent used by the background glow; follows the theme. */
    var Glow by mutableStateOf(Color(0xFFC1A88B))
    /** Whether the app backdrop draws grain and glow. AMOLED keeps pure black pixels. */
    var Textured = true
}

/** Visual themes. Keys are persisted; keep them stable. */
enum class StoneThemeSpec(val key: String, val background: Color, val surface: Color, val chip: Color,
    val border: Color, val glow: Color, val textured: Boolean) {
    // Soft, calm tones: warm beige/taupe bases, no blue. The keys above stay as they are (persisted).
    DARK("dark", Color(0xFF2B2620), Color(0xFF362F27), Color(0xFF3A332A), Color(0xFF4A4136), Color(0xFFC1A88B), true),
    GRAY("gray", Color(0xFF302C27), Color(0xFF3B3630), Color(0xFF3F3931), Color(0xFF51493F), Color(0xFFD3C4AE), true),
    MIDNIGHT("midnight", Color(0xFF221D18), Color(0xFF2E271F), Color(0xFF2F281F), Color(0xFF433A2E), Color(0xFFC1A88B), true),
    AMOLED("amoled", Color(0xFF100D0A), Color(0xFF1A1612), Color(0xFF1A1612), Color(0xFF2A241D), Color(0xFFC5A65C), false),
    COFFEE("coffee", Color(0xFF2A211A), Color(0xFF372D24), Color(0xFF33291F), Color(0xFF4F4034), Color(0xFFC89B6D), true),
    GOLDEN("golden", Color(0xFF2D2619), Color(0xFF3A3120), Color(0xFF362D1C), Color(0xFF554729), Color(0xFFC5A65C), true),
    OCEAN("ocean", Color(0xFF2A2823), Color(0xFF37342D), Color(0xFF33302A), Color(0xFF4D4A40), Color(0xFFA8B0A0), true),
    FOREST("forest", Color(0xFF26261F), Color(0xFF33332A), Color(0xFF2E2E26), Color(0xFF4A4A3D), Color(0xFFA9B08F), true),
    WINE("wine", Color(0xFF2C221F), Color(0xFF3A2E2A), Color(0xFF352A26), Color(0xFF54433E), Color(0xFFC49A8A), true),
    VIOLET("violet", Color(0xFF2A2528), Color(0xFF372F34), Color(0xFF332B30), Color(0xFF4F444B), Color(0xFFB9A3AE), true),
    SLATE("slate", Color(0xFF2A2A2C), Color(0xFF36363A), Color(0xFF313135), Color(0xFF4B4B51), Color(0xFFB8B2A8), true);

    companion object {
        val keys = entries.map { it.key }.toSet()
        fun from(key: String) = entries.firstOrNull { it.key == key } ?: DARK
    }
}

@Composable fun StoneTheme(mode: String = "dark", content: @Composable () -> Unit) {
    val spec = StoneThemeSpec.from(mode)
    val accent = StoneLook.accentColor
    StonePalette.Background = spec.background
    StonePalette.Surface = spec.surface
    StonePalette.Chip = spec.chip
    StonePalette.Border = spec.border
    StonePalette.Glow = spec.glow
    StonePalette.Textured = spec.textured
    StonePalette.Yellow = accent
    StonePalette.Text = StoneLook.textInk.resolve(accent, StoneLook.customText)
    StonePalette.IconTint = StoneLook.iconInk.resolve(accent, StoneLook.customIcon)
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * StoneLook.fontScale)) {
        MaterialTheme(colorScheme = darkColorScheme(
            primary = accent, onPrimary = StonePalette.OnAccent,
            background = spec.background, surface = spec.surface,
            surfaceContainerLow = spec.chip, surfaceContainer = spec.surface,
            surfaceContainerHigh = spec.surface, outline = spec.border, outlineVariant = spec.border,
            onBackground = StonePalette.Text, onSurface = StonePalette.Text,
            onSurfaceVariant = Color(0xFFA0A0A5), error = Color(0xFFFF4C4C),
        ), typography = stoneTypography(StoneLook.fontStyle), content = { StoneTextStyle(StoneLook.fontStyle, content) })
    }
}

/** Los textos sin estilo de la escala (con tamaño propio) también llevan la letra elegida. */
@Composable private fun StoneTextStyle(style: String, content: @Composable () -> Unit) {
    val family = fontFamilyOf(style)
    val italic = style == "italic"
    val current = androidx.compose.material3.LocalTextStyle.current
    val styled = if (family == null && !italic) current else current.copy(fontFamily = family ?: current.fontFamily,
        fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else current.fontStyle)
    androidx.compose.material3.ProvideTextStyle(styled, content)
}

private fun fontFamilyOf(style: String): androidx.compose.ui.text.font.FontFamily? = when (style) {
    "serif" -> androidx.compose.ui.text.font.FontFamily.Serif
    "mono" -> androidx.compose.ui.text.font.FontFamily.Monospace
    else -> null
}

/** Material type scale; the letter style changes every style: "italic" slants it, "serif" and "mono" change the family. */
private fun stoneTypography(style: String): androidx.compose.material3.Typography {
    val base = androidx.compose.material3.Typography()
    val family = fontFamilyOf(style)
    val italic = style == "italic"
    if (family == null && !italic) return base
    fun androidx.compose.ui.text.TextStyle.restyled() = copy(
        fontFamily = family ?: fontFamily,
        fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else fontStyle)
    return base.copy(displayLarge = base.displayLarge.restyled(), displayMedium = base.displayMedium.restyled(),
        displaySmall = base.displaySmall.restyled(), headlineLarge = base.headlineLarge.restyled(),
        headlineMedium = base.headlineMedium.restyled(), headlineSmall = base.headlineSmall.restyled(),
        titleLarge = base.titleLarge.restyled(), titleMedium = base.titleMedium.restyled(), titleSmall = base.titleSmall.restyled(),
        bodyLarge = base.bodyLarge.restyled(), bodyMedium = base.bodyMedium.restyled(), bodySmall = base.bodySmall.restyled(),
        labelLarge = base.labelLarge.restyled(), labelMedium = base.labelMedium.restyled(), labelSmall = base.labelSmall.restyled())
}
