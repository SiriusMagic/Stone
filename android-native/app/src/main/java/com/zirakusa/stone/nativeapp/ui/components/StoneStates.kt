package com.zirakusa.stone.nativeapp.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.system.rememberOnline
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/*
 * «Estados y errores», Stone's copy of the family's shared states (familia › ui/States.kt, same API without the
 * Familia prefix), drawn with Stone's own palette so the accent follows Personalizado. Rules:
 *  - Empty: say what goes here and what to do, with the action as a button when there is one.
 *  - Loading: the silhouette of what is coming (StoneSkeleton…), not a lone spinner, when it takes more than a blink.
 *  - Field: the error under the field it belongs to, as soon as the person can fix it; never only in a toast.
 *  - Failed: what happened in plain words and always a way out (onBack is required); «Reintentar» when it can help.
 *  - Offline: a thin banner on top while the phone has no internet, only where Stone uses the internet.
 */

/** What a screen is showing: the four states every list or page that loads something goes through. */
sealed interface StoneLoad<out T> {
    data object Loading : StoneLoad<Nothing>
    data object Empty : StoneLoad<Nothing>
    data class Ready<T>(val value: T) : StoneLoad<T>
    /** [reason] is for the person, already in their language; null shows the shared «Algo salió mal». */
    data class Failed(val reason: String? = null) : StoneLoad<Nothing>

    companion object {
        /** A loaded list: [Empty] when it has nothing, else [Ready]. */
        fun <T> of(items: List<T>): StoneLoad<List<T>> = if (items.isEmpty()) Empty else Ready(items)

        /** [Result] of a load: its list as [of], or [Failed] with [reason] of the failure. */
        fun <T> of(result: Result<List<T>>, reason: (Throwable) -> String? = { null }): StoneLoad<List<T>> =
            result.fold({ of(it) }, { Failed(reason(it)) })

        /** A list still on its way ([items] null) is [Loading]; [failed] (with its [reason]) wins over an empty answer. */
        fun <T> of(items: List<T>?, failed: Boolean, reason: String? = null): StoneLoad<List<T>> = when {
            failed -> Failed(reason)
            items == null -> Loading
            else -> of(items)
        }
    }
}

/** An empty screen that says what goes here and what to do: icon, title, one or two lines and the action, if any. */
@Composable fun StoneEmptyState(icon: ImageVector, title: String, message: String, modifier: Modifier = Modifier,
                                actionLabel: String? = null, onAction: (() -> Unit)? = null) =
    StateColumn(modifier) {
        StateIcon(icon, StonePalette.Yellow, StonePalette.Yellow)
        StateTexts(title, message)
        if (actionLabel != null && onAction != null) Button(onAction, Modifier.padding(top = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StonePalette.Yellow, contentColor = StonePalette.OnAccent)) {
            Text(actionLabel)
        }
    }

/**
 * Something failed («404 con salida»): what happened and a way out. [onBack] is required so no error is a dead end;
 * [onRetry] adds «Reintentar» when trying again can help (no connection, a file that may be back).
 */
@Composable fun StoneErrorState(onBack: () -> Unit, modifier: Modifier = Modifier,
                                title: String = stringResource(R.string.state_error_title),
                                message: String = stringResource(R.string.state_error_message),
                                icon: ImageVector = Icons.Outlined.ErrorOutline,
                                onRetry: (() -> Unit)? = null, backLabel: String = stringResource(R.string.state_back)) =
    StateColumn(modifier) {
        StateIcon(icon, StonePalette.Danger, StonePalette.Danger)
        StateTexts(title, message)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onBack, colors = ButtonDefaults.outlinedButtonColors(contentColor = StonePalette.Text)) { Text(backLabel) }
            if (onRetry != null) Button(onRetry, colors = ButtonDefaults.buttonColors(containerColor = StonePalette.Yellow,
                contentColor = StonePalette.OnAccent)) { Text(stringResource(R.string.state_retry)) }
        }
    }

/** The error of one field, right under it, while there is one. Pair it with the field's isError. */
@Composable fun StoneFieldError(message: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(message != null, modifier, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Row(Modifier.padding(start = 4.dp, top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite; error(message.orEmpty()) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(16.dp), tint = StonePalette.Danger)
            Text(message.orEmpty(), color = StonePalette.Danger, fontSize = 13.sp)
        }
    }
}

/** «Sin conexión» on top of the screen while [offline]; slides in and out. */
@Composable fun StoneOfflineBanner(offline: Boolean, modifier: Modifier = Modifier,
                                   message: String = stringResource(R.string.state_offline)) {
    AnimatedVisibility(offline, modifier, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Row(Modifier.fillMaxWidth().background(StonePalette.Chip).padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.CloudOff, null, Modifier.size(18.dp), tint = StonePalette.Muted)
            Text(message, color = StonePalette.Text, fontSize = 14.sp)
        }
    }
}

/** The banner fed by the phone's connection ([rememberOnline]); Stone declares ACCESS_NETWORK_STATE. */
@Composable fun StoneOfflineBanner(modifier: Modifier = Modifier) {
    val online by rememberOnline()
    StoneOfflineBanner(!online, modifier)
}

/** A block that breathes while its content loads: give it the size and shape of what is coming. */
@Composable fun StoneSkeleton(modifier: Modifier, shape: Shape = RoundedCornerShape(8.dp), color: Color = StonePalette.Chip) {
    val pulse by rememberInfiniteTransition(label = "skeleton")
        .animateFloat(.45f, .9f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    Box(modifier.clip(shape).alpha(pulse).background(color))
}

/**
 * The silhouette of a list while it loads: [rows] lines with a picture ([avatar] size, 0 for none) and two texts.
 * [avatarShape] follows what is coming (Stone's covers are rounded squares).
 */
@Composable fun StoneSkeletonList(modifier: Modifier = Modifier, rows: Int = 6, avatar: Dp = 44.dp,
                                  avatarShape: Shape = CircleShape, color: Color = StonePalette.Chip) {
    val loading = stringResource(R.string.state_loading)
    Column(modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = loading; progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }.padding(horizontal = 4.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        repeat(rows) { i ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (avatar > 0.dp) StoneSkeleton(Modifier.size(avatar), avatarShape, color)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StoneSkeleton(Modifier.fillMaxWidth(if (i % 2 == 0) .7f else .55f).height(14.dp), color = color)
                    StoneSkeleton(Modifier.fillMaxWidth(if (i % 2 == 0) .4f else .5f).height(11.dp), color = color)
                }
            }
        }
    }
}

/** The silhouette of a grid of pictures (video thumbnails, covers) while it loads. */
@Composable fun StoneSkeletonGrid(modifier: Modifier = Modifier, columns: Int = 2, rows: Int = 3, gap: Dp = 12.dp) {
    val loading = stringResource(R.string.state_loading)
    Column(modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = loading; progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }, verticalArrangement = Arrangement.spacedBy(gap)) {
        repeat(rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                repeat(columns) { StoneSkeleton(Modifier.weight(1f).height(110.dp), RoundedCornerShape(14.dp)) }
            }
        }
    }
}

/**
 * The right screen for [load]: the skeleton while loading, [empty] when there is nothing, the error with a way out when
 * it failed, else [content].
 */
@Composable fun <T> StoneLoadContent(load: StoneLoad<T>, onBack: () -> Unit, modifier: Modifier = Modifier,
                                     onRetry: (() -> Unit)? = null,
                                     loading: @Composable () -> Unit = { StoneSkeletonList(modifier) },
                                     empty: @Composable () -> Unit, content: @Composable (T) -> Unit) = when (load) {
    StoneLoad.Loading -> loading()
    StoneLoad.Empty -> empty()
    is StoneLoad.Failed -> if (load.reason == null) StoneErrorState(onBack, modifier, onRetry = onRetry)
        else StoneErrorState(onBack, modifier, message = load.reason, onRetry = onRetry)
    is StoneLoad.Ready -> content(load.value)
}

/** Centred column of a state (inside a list it takes only its own height). */
@Composable private fun StateColumn(modifier: Modifier, content: @Composable () -> Unit) =
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }

@Composable private fun StateIcon(icon: ImageVector, back: Color, tint: Color) =
    Box(Modifier.size(72.dp).clip(CircleShape).background(back.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(36.dp), tint = tint)
    }

@Composable private fun StateTexts(title: String, message: String) {
    Text(title, Modifier.semantics { heading() }, color = StonePalette.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center)
    Text(message, color = StonePalette.Muted, fontSize = 15.sp, textAlign = TextAlign.Center)
}
