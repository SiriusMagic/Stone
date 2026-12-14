package com.zirakusa.stone.nativeapp.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.LayoutDirection

/**
 * Flips a direction icon (back arrow, chevron) in right-to-left languages (العربية, עברית, فارسی, اردو, پنجابی) for the
 * icons that have no `Icons.AutoMirrored` version. Media icons (play, skip, ±10 s) keep their direction on purpose.
 */
fun Modifier.mirrorInRtl(): Modifier = drawWithContent {
    if (layoutDirection == LayoutDirection.Rtl) scale(scaleX = -1f, scaleY = 1f) { this@drawWithContent.drawContent() }
    else drawContent()
}
