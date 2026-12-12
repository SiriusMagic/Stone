package com.zirakusa.stone.nativeapp.feature.settings.look

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.zirakusa.stone.nativeapp.MainActivity
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.persistence.LookImages
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.ui.components.StoneAvatar
import com.zirakusa.stone.nativeapp.ui.theme.LauncherIcon
import com.zirakusa.stone.nativeapp.ui.theme.StoneAccent
import com.zirakusa.stone.nativeapp.ui.theme.StoneInk
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Ajustes › Temas y personalización: a live preview, then three tabs (Apariencia, Reproductor,
 * Identidad) instead of one long scroll. Owns the state; every change is saved and shown at once.
 */
private val lookTab = mutableIntStateOf(0)

@Composable internal fun LookSettings(store: StoneSettingsStore?, theme: String, onTheme: (String) -> Unit) {
    fun persist() { store?.let(StoneLook::save) }
    // Kept outside the composition: rememberSaveable is dropped when this page leaves and re-enters
    // composition (a text-size change re-lays out the whole app), which jumped back to Apariencia.
    var tab by lookTab
    // The home-screen widget wears the accent and the mascot: redraw it once on leaving.
    val context = LocalContext.current
    DisposableEffect(Unit) { onDispose { com.zirakusa.stone.nativeapp.playback.StoneWidgetProvider.refresh(context) } }
    Text(stringResource(R.string.custom_intro), color = StonePalette.Muted, fontSize = 13.sp,
        modifier = Modifier.padding(bottom = 10.dp))
    LookPreview()
    val tabs = listOf(R.string.look_tab_appearance, R.string.look_tab_player, R.string.look_tab_identity)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp)) {
        tabs.forEachIndexed { index, label ->
            SegmentedButton(tab == index, { tab = index }, SegmentedButtonDefaults.itemShape(index, tabs.size),
                colors = SegmentedButtonDefaults.colors(activeContainerColor = StonePalette.Yellow.copy(alpha = .18f),
                    activeContentColor = StonePalette.Yellow, activeBorderColor = StonePalette.Yellow.copy(alpha = .5f),
                    inactiveContainerColor = Color.Transparent, inactiveBorderColor = StonePalette.Border),
                icon = {}) { Text(stringResource(label), maxLines = 1, fontSize = 13.sp) }
        }
    }
    when (tab) {
        0 -> AppearanceTab(theme, onTheme, ::persist)
        1 -> PlayerTab(::persist)
        else -> IdentityTab(::persist)
    }
    // Quiet and last: it must not compete with "Crear acceso directo".
    OutlinedButton(onClick = { store?.let(StoneLook::reset) }, Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 12.dp),
        border = BorderStroke(1.dp, StonePalette.Danger.copy(alpha = .35f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = StonePalette.Danger.copy(alpha = .85f))) {
        Text(stringResource(R.string.custom_reset))
    }
}

/** Theme, one accent block (quick colours + "Mío" opening the free picker), text and icon colours, background. */
@Composable private fun AppearanceTab(theme: String, onTheme: (String) -> Unit, persist: () -> Unit) {
    val context = LocalContext.current
    val backgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching { LookImages.save(context, uri, "background", 1600) }
            .onSuccess { StoneLook.backgroundImage = it; persist() }
    }
    Spacer(Modifier.height(12.dp))
    ThemeGrid(theme, onTheme)

    LookSection(R.string.custom_accent)
    val accent = StoneLook.accentColor
    val custom = StoneAccent.CUSTOM.ordinal
    Swatches(StoneAccent.entries.map { (if (it == StoneAccent.CUSTOM) StoneLook.customAccent else it.color) to it.label },
        StoneLook.accent.ordinal, content = { index -> AccentMark(index, index == custom) }) {
        StoneLook.accent = StoneAccent.entries[it]; persist()
    }
    if (StoneLook.accent == StoneAccent.CUSTOM) {
        LookColorPalette(StoneLook.customAccent) { StoneLook.customAccent = it; persist() }
        CustomAccentEditor(StoneLook.customAccent) { StoneLook.customAccent = it; persist() }
    }
    LookSection(R.string.custom_text_color)
    Swatches(StoneInk.entries.map { it.resolve(accent) to it.label }, StoneLook.textInk.ordinal) {
        StoneLook.textInk = StoneInk.entries[it]; persist()
    }
    LookSection(R.string.custom_icon_color)
    Swatches(StoneInk.entries.map { it.resolve(accent) to it.label }, StoneLook.iconInk.ordinal) {
        StoneLook.iconInk = StoneInk.entries[it]; persist()
    }
    LookSection(R.string.custom_background)
    ImageChoice(StoneLook.backgroundImage != null, { backgroundPicker.launch("image/*") }) {
        StoneLook.backgroundImage = null; persist()
    }
    if (StoneLook.backgroundImage != null) LookBackgroundEditor(persist)
}

/** Inside an accent circle: a check on the chosen one; "Mío" shows a colour wheel and + until chosen. */
@Composable private fun AccentMark(index: Int, isCustom: Boolean) {
    val selected = StoneLook.accent.ordinal == index
    if (isCustom && !selected) Box(Modifier.fillMaxSize().clip(CircleShape).background(Brush.sweepGradient(
        (0..6).map { Color.hsv(it * 60f % 360f, .85f, 1f) })), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Add, null, tint = Color.White, modifier = Modifier.size(22.dp))
    } else if (selected) {
        val fill = if (isCustom) StoneLook.customAccent else StoneAccent.entries[index].color
        Icon(Icons.Outlined.Check, null, tint = if (fill.luminanceIsLight()) Color.Black else Color.White)
    }
}

/** Cover shape (with "Girar al reproducir"), letter size and style, icon size. */
@Composable private fun PlayerTab(persist: () -> Unit) {
    LookSection(R.string.artwork_shape)
    LookArtworkShape(persist)
    LookSection(R.string.custom_font_size)
    ScaleSlider(StoneLook.fontScale, .8f..1.4f) { StoneLook.fontScale = it; persist() }
    LookSection(R.string.custom_font_style)
    LookFontStyle(persist)
    LookSection(R.string.custom_icon_size)
    ScaleSlider(StoneLook.iconScale, .8f..1.5f) { StoneLook.iconScale = it; persist() }
}

/** Mascot and home icon, your own image, and the name + shortcut card. */
@Composable private fun IdentityTab(persist: () -> Unit) {
    val context = LocalContext.current
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching { LookImages.save(context, uri, "avatar", 512) }
            .onSuccess { StoneLook.avatarImage = it; persist() }
    }
    LookSection(R.string.custom_launcher_icon)
    MascotPicker(LauncherIcon.current) { LauncherIcon.apply(context, it) }
    Text(stringResource(R.string.custom_launcher_icon_hint), color = StonePalette.Muted, fontSize = 12.sp,
        lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp))
    LookSection(R.string.custom_avatar)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StoneAvatar(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)))
        ImageChoice(StoneLook.avatarImage != null, { avatarPicker.launch("image/*") }) {
            StoneLook.avatarImage = null; persist()
        }
    }
    LookSection(R.string.custom_app_name)
    // Name and shortcut together in one card; Android's limitation as a small, quiet note.
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = StonePalette.Surface,
        border = BorderStroke(1.dp, StonePalette.Border)) {
        Column(Modifier.padding(14.dp)) {
            OutlinedTextField(StoneLook.appTitle, { StoneLook.appTitle = it.take(30); persist() }, Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text(stringResource(R.string.app_name)) },
                supportingText = { Text(stringResource(R.string.custom_app_name_hint)) })
            Button(onClick = { if (!pinShortcut(context)) Toast.makeText(context, R.string.custom_shortcut_unsupported,
                Toast.LENGTH_LONG).show() }, Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(stringResource(R.string.custom_shortcut))
            }
        }
    }
    Text(stringResource(R.string.custom_shortcut_hint), color = StonePalette.Hint, fontSize = 11.sp, lineHeight = 15.sp,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp))
}

/** Home-screen shortcut with the custom name and image (launcher label/icon can't be changed). */
private fun pinShortcut(context: android.content.Context): Boolean {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
    val label = StoneLook.appTitle.ifBlank { context.getString(R.string.app_name) }
    val bitmap = LookImages.load(StoneLook.avatarImage, 256)
    val icon = bitmap?.let(IconCompat::createWithBitmap) ?: IconCompat.createWithResource(context, LauncherIcon.current.drawable)
    val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
    val shortcut = ShortcutInfoCompat.Builder(context, "stone-custom-${System.currentTimeMillis()}")
        .setShortLabel(label).setLongLabel(label).setIcon(icon).setIntent(intent).build()
    return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
}
