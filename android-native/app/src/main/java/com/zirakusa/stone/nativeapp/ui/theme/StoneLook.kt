package com.zirakusa.stone.nativeapp.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore

/** Accent colour that replaces Stone's gold everywhere (lines, highlights, active icons). */
enum class StoneAccent(val key: String, val color: Color, val label: Int) {
    GOLD("gold", Color(0xFFC5A65C), R.string.color_gold),
    ORANGE("orange", Color(0xFFFF8A3D), R.string.color_orange),
    BLUE("blue", Color(0xFF4FB3FF), R.string.color_blue),
    TEAL("teal", Color(0xFF3FD0D4), R.string.color_teal),
    WHITE("white", Color(0xFFF2F2F5), R.string.color_white),
    COFFEE("coffee", Color(0xFFC89B6D), R.string.color_coffee),
    /** Crema de la paleta de Stone; también es el color que comparten todas las apps de la familia. */
    VANILLA("vanilla", Color(0xFFE7CDB2), R.string.color_vanilla),
    GREEN("green", Color(0xFF4CD27A), R.string.color_green),
    RED("red", Color(0xFFFF5C6C), R.string.color_red),
    PURPLE("purple", Color(0xFFB388FF), R.string.color_purple),
    PINK("pink", Color(0xFFFF7EB6), R.string.color_pink),
    /** Any colour the user mixes; the value lives in [StoneLook.customAccent]. */
    CUSTOM("custom", Color.Unspecified, R.string.color_custom);

    companion object { fun from(key: String) = entries.firstOrNull { it.key == key } ?: GOLD }
}

/** Colours offered for text and icons. */
enum class StoneInk(val key: String, val color: Color, val label: Int) {
    WHITE("white", Color.White, R.string.color_white),
    SOFT("soft", Color(0xFFD8D6DE), R.string.color_soft),
    ACCENT("accent", Color.Unspecified, R.string.color_accent),
    BLUE("blue", Color(0xFF9ED3FF), R.string.color_blue),
    COFFEE("coffee", Color(0xFFE7CDB2), R.string.color_coffee),
    GREEN("green", Color(0xFFB9F0C9), R.string.color_green),
    /** Any colour picked on the palette; the value lives in [StoneLook.customText] / [StoneLook.customIcon]. */
    CUSTOM("custom", Color.Unspecified, R.string.color_custom);

    fun resolve(accent: Color, custom: Color = Color.White) = when (this) { ACCENT -> accent; CUSTOM -> custom; else -> color }
    companion object { fun from(key: String, fallback: StoneInk) = entries.firstOrNull { it.key == key } ?: fallback }
}

/**
 * User customisation ("Ajustes > Personalizado"). Snapshot state so every screen updates the
 * moment a value changes; persisted in the settings database.
 */
object StoneLook {
    var accent by mutableStateOf(StoneAccent.GOLD)
    /** Colour used when [accent] is [StoneAccent.CUSTOM]. */
    var customAccent by mutableStateOf(Color(0xFFC5A65C))
    var textInk by mutableStateOf(StoneInk.WHITE)
    var iconInk by mutableStateOf(StoneInk.WHITE)
    /** Palette colours for letters and icons, used when the ink is [StoneInk.CUSTOM]. */
    var customText by mutableStateOf(Color.White)
    var customIcon by mutableStateOf(Color.White)
    var fontScale by mutableFloatStateOf(DEFAULT_FONT_SCALE)
    var iconScale by mutableFloatStateOf(1f)
    /** App-private copy of the chosen background image, or null. */
    var backgroundImage by mutableStateOf<String?>(null)
    /** How much of the background image shows through (0.1-0.9); the rest is the theme colour. */
    var backgroundOpacity by mutableFloatStateOf(DEFAULT_OPACITY)
    /** "wallpaper": the whole image evenly; "focus": clear in the centre, darker towards the edges. */
    var backgroundMode by mutableStateOf("wallpaper")
    /** Player artwork: "square", "round_spin" (turns while playing), "round" or "fullscreen". */
    var artworkShape by mutableStateOf("square")
    /** Letter style of the whole app: "roman" (upright, the default), "italic", "serif" or "mono". */
    var fontStyle by mutableStateOf("roman")
    /** App-private copy of the image that replaces the penguin, or null. */
    var avatarImage by mutableStateOf<String?>(null)
    /** Name shown inside Stone (the launcher label itself can't be changed by an app). */
    var appTitle by mutableStateOf("")
    /** Songs view: "grid" (Grande), "list" or "compact". */
    var songLayout by mutableStateOf("list")
        private set
    private var store: StoneSettingsStore? = null

    /** The accent actually drawn, whichever swatch is selected. */
    val accentColor: Color get() = if (accent == StoneAccent.CUSTOM) customAccent else accent.color

    fun chooseSongLayout(key: String) { songLayout = key; store?.setLook("songLayout", key) }

    /** Saves the current values with the store given at [load] (used by automation). */
    fun persist() { store?.let(::save) }

    fun load(store: StoneSettingsStore) {
        this.store = store
        songLayout = store.look("songLayout", "list")
        accent = StoneAccent.from(store.look("accent", "gold"))
        customAccent = parseHex(store.look("customAccent", "")) ?: Color(0xFFC5A65C)
        textInk = StoneInk.from(store.look("textInk", "white"), StoneInk.WHITE)
        iconInk = StoneInk.from(store.look("iconInk", "white"), StoneInk.WHITE)
        customText = parseHex(store.look("customText", "")) ?: Color.White
        customIcon = parseHex(store.look("customIcon", "")) ?: Color.White
        fontScale = store.look("fontScale", DEFAULT_FONT_SCALE.toString()).toFloatOrNull()?.coerceIn(.8f, 1.4f) ?: DEFAULT_FONT_SCALE
        iconScale = store.look("iconScale", "1").toFloatOrNull()?.coerceIn(.8f, 1.5f) ?: 1f
        backgroundImage = store.look("backgroundImage", "").ifBlank { null }
        backgroundOpacity = store.look("backgroundOpacity", "").toFloatOrNull()?.coerceIn(.1f, .9f) ?: DEFAULT_OPACITY
        fontStyle = store.look("fontStyle", "roman").takeIf { it in FONT_STYLES } ?: "roman"
        artworkShape = store.look("artworkShape", "square").takeIf { it in ARTWORK_SHAPES } ?: "square"
        backgroundMode = store.look("backgroundMode", "wallpaper").takeIf { it in setOf("wallpaper", "focus") } ?: "wallpaper"
        avatarImage = store.look("avatarImage", "").ifBlank { null }
        appTitle = store.look("appTitle", "")
    }

    fun save(store: StoneSettingsStore) {
        store.setLook("accent", accent.key)
        store.setLook("customAccent", hex(customAccent))
        store.setLook("textInk", textInk.key)
        store.setLook("iconInk", iconInk.key)
        store.setLook("customText", hex(customText))
        store.setLook("customIcon", hex(customIcon))
        store.setLook("fontScale", fontScale.toString())
        store.setLook("iconScale", iconScale.toString())
        store.setLook("backgroundImage", backgroundImage.orEmpty())
        store.setLook("backgroundOpacity", backgroundOpacity.toString())
        store.setLook("backgroundMode", backgroundMode)
        store.setLook("artworkShape", artworkShape)
        store.setLook("fontStyle", fontStyle)
        store.setLook("avatarImage", avatarImage.orEmpty())
        store.setLook("appTitle", appTitle)
    }

    fun reset(store: StoneSettingsStore) { this.store = store; resetDefaults() }

    /** Back to Stone's defaults; saved when a store was given. */
    fun resetDefaults() {
        accent = StoneAccent.GOLD; customAccent = Color(0xFFC5A65C); textInk = StoneInk.WHITE; iconInk = StoneInk.WHITE
        customText = Color.White; customIcon = Color.White
        fontScale = DEFAULT_FONT_SCALE; iconScale = 1f; backgroundImage = null; avatarImage = null; appTitle = ""
        backgroundOpacity = DEFAULT_OPACITY; backgroundMode = "wallpaper"; artworkShape = "square"; fontStyle = "roman"
        persist()
    }

    const val DEFAULT_OPACITY = .38f
    val FONT_STYLES = listOf("roman", "italic", "serif", "mono")
    /** Text 2 % larger than the system size by default. */
    const val DEFAULT_FONT_SCALE = 1.02f
    val ARTWORK_SHAPES = listOf("round_spin", "square", "round", "fullscreen")

    /** "#RRGGBB" for a colour (alpha is always opaque). */
    fun hex(color: Color): String = "#%06X".format(color.toArgb() and 0xFFFFFF)

    /** Parses "#RRGGBB" or "RRGGBB"; null when the text is not a colour. */
    fun parseHex(text: String): Color? {
        val digits = text.trim().removePrefix("#")
        if (digits.length != 6 || !digits.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return Color(0xFF000000 or digits.toLong(16))
    }
}
