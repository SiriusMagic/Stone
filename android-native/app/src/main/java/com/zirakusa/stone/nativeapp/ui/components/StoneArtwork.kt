package com.zirakusa.stone.nativeapp.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.zirakusa.stone.nativeapp.data.library.artwork.ArtworkLoader

/** [seed] picks the placeholder's colours (usually the title), so each song keeps its own. */
@Composable fun StoneArtwork(uri: String?, modified: Long, modifier: Modifier = Modifier, seed: String? = uri) {
    val context = LocalContext.current.applicationContext
    val artwork by produceState<Bitmap?>(null, uri, modified) {
        value = null
        if (uri != null) value = ArtworkLoader.load(context, uri, modified)
    }
    val bitmap = artwork
    if (bitmap != null) Box(modifier) {
        Image(bitmap.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    } else ArtworkPlaceholder(seed, modifier)
}

/** A file without a cover: a subtle diagonal gradient and a light note instead of a flat grey box. */
@Composable fun ArtworkPlaceholder(seed: String?, modifier: Modifier = Modifier,
    glyph: StoneGlyph = StoneGlyph.Note) {
    val (top, bottom) = remember(seed) { placeholderColors(seed.orEmpty()) }
    Box(modifier.background(Brush.linearGradient(listOf(top, bottom))), contentAlignment = Alignment.Center) {
        StoneIcon(glyph, color = Color.White.copy(alpha = .55f), size = 24)
    }
}

/** Dark, low-saturation pair: varied enough to tell songs apart, quiet enough for a list. */
internal fun placeholderColors(seed: String): Pair<Color, Color> {
    val hue = ((seed.hashCode().toLong() and 0x7fffffff) % 360).toFloat()
    return Color.hsv(hue, .38f, .34f) to Color.hsv((hue + 40f) % 360f, .45f, .16f)
}
