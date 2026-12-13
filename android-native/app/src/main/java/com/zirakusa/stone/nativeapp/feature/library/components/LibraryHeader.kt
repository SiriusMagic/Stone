package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.library.QuickActionDefinition
import com.zirakusa.stone.nativeapp.ui.components.*
import kotlinx.coroutines.launch

/**
 * On top: the mascot, ANC, the quick tools button (it shows the active sound mode) and Ajustes. The sound modes (battery, balance, cine, night) live in "Herramientas rápidas".
 */
@Composable fun LibraryHeader(onSettings: () -> Unit, onPenguinClick: () -> Unit = {},
    quickActions: List<QuickActionDefinition> = emptyList(), activeQuickActionIds: Set<String> = emptySet(),
    onQuickTools: () -> Unit = {}, onAnc: (() -> Unit)? = null, compact: Boolean = false) {
    // "Encoger la cabecera": while the list scrolls down the bar gets shorter and the mascot smaller.
    val avatar by animateDpAsState(if (compact) 32.dp else 44.dp, tween(180), label = "header-avatar")
    val vertical by animateDpAsState(if (compact) 2.dp else 8.dp, tween(180), label = "header-padding")
    val penguinMotion = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = vertical, bottom = vertical),
        verticalAlignment = Alignment.CenterVertically) {
        StoneAvatar(
            Modifier.size(avatar).clip(RoundedCornerShape(12.dp)).clickable {
                onPenguinClick()
                scope.launch {
                    penguinMotion.snapTo(0f)
                    penguinMotion.animateTo(1f, tween(180))
                    penguinMotion.animateTo(0f, tween(260))
                }
            }.graphicsLayer {
                rotationZ = (penguinMotion.value * 8f) - 4f
                translationY = (kotlin.math.sin(penguinMotion.value * Math.PI) * -3.5f).toFloat()
            }, stringResource(R.string.stone))
        Spacer(Modifier.weight(1f))
        onAnc?.let { AncButton(it) }
        if (quickActions.isNotEmpty()) QuickToolsButton(quickActions, activeQuickActionIds, onQuickTools)
        StoneIconButton(StoneGlyph.Settings, stringResource(R.string.settings), onSettings)
    }
}
