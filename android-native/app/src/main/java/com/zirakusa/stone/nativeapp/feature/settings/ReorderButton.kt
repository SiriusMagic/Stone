package com.zirakusa.stone.nativeapp.feature.settings

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/** A tap moves once; holding the control keeps moving the same item. */
@Composable internal fun RepeatingReorderButton(enabled: Boolean, icon: ImageVector,
    description: String, onMove: () -> Unit) {
    val latestMove by rememberUpdatedState(onMove)
    Box(
        modifier = Modifier
            .size(48.dp)
            .alpha(if (enabled) 1f else .35f)
            .semantics {
                role = Role.Button
                contentDescription = description
                onClick(label = description) {
                    if (!enabled) return@onClick false
                    latestMove()
                    true
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val gestureScope = CoroutineScope(coroutineContext)
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var repeated = false
                    val repeatJob = gestureScope.launch {
                        delay(android.view.ViewConfiguration.getLongPressTimeout().toLong())
                        repeated = true
                        latestMove()
                        while (isActive) {
                            delay(120)
                            latestMove()
                        }
                    }
                    val up = waitForUpOrCancellation()
                    repeatJob.cancel()
                    if (!repeated && up != null) latestMove()
                    if (repeated) up?.consume()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null)
    }
}
