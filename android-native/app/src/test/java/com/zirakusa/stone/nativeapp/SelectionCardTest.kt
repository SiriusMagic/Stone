package com.zirakusa.stone.nativeapp

import android.graphics.Region
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.feature.library.components.HuggingCornerShape
import com.zirakusa.stone.nativeapp.feature.library.components.LibrarySongRow
import com.zirakusa.stone.nativeapp.feature.library.components.SelectableCard
import com.zirakusa.stone.nativeapp.feature.library.components.SelectionHug
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La tarjeta marcada abraza el check con su propia esquina (sin arcos sueltos). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SelectionCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theCheckSitsInACarvedCornerAndTheCardKeepsItsBody() {
        val density = Density(1f)
        val outline = HuggingCornerShape(16.dp).createOutline(Size(264f, 136f), LayoutDirection.Ltr, density)
        assertTrue(outline is Outline.Generic)
        val region = Region().apply {
            setPath((outline as Outline.Generic).path.asAndroidPath(), Region(0, 0, 264, 136))
        }
        val center = (SelectionHug.Center.value).toInt()
        assertFalse("el check queda fuera de la tarjeta", region.contains(center, center))
        assertFalse(region.contains(2, 2))
        assertTrue(region.contains(132, 68))
        assertTrue(region.contains(2, 120))
        assertTrue(region.contains(250, 4))
    }

    @Test fun aTileTooLowForTheNotchStaysRounded() {
        val outline = HuggingCornerShape(16.dp).createOutline(Size(84f, 47f), LayoutDirection.Ltr, Density(1f))
        assertTrue(outline is Outline.Rounded)
    }

    @Test fun checkedCardScreenshot() {
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SelectableCard(true, 22.dp, false, Modifier.width(160.dp).aspectRatio(1f), background = Color(0xFF2A2F3A)) { Box(Modifier) }
                SelectableCard(false, 22.dp, false, Modifier.width(160.dp).aspectRatio(1f), background = Color(0xFF2A2F3A)) { Box(Modifier) }
            }
        } } }
        onView(isRoot()).captureRoboImage("build/screenshots/stone-selection-card.png")
    }

    /** En la lista el check va a la medida de la carátula: cabe en la normal (52 dp), la compacta y las de video. */
    @Test fun theListCoversAlsoHugTheirSmallCheck() {
        val density = Density(1f)
        val cases = listOf(Triple(Size(52f, 52f), 12.dp, SelectionHug.List), Triple(Size(44f, 44f), 10.dp, SelectionHug.ListCompact),
            Triple(Size(84f, 47f), 10.dp, SelectionHug.ListCompact), Triple(Size(132f, 74f), 10.dp, SelectionHug.Row))
        for ((size, corner, hug) in cases) {
            val outline = HuggingCornerShape(corner, hug).createOutline(size, LayoutDirection.Ltr, density)
            assertTrue("$size", outline is Outline.Generic)
            val region = Region().apply {
                setPath((outline as Outline.Generic).path.asAndroidPath(), Region(0, 0, size.width.toInt(), size.height.toInt()))
            }
            val center = hug.center.value.toInt()
            assertFalse("el check queda fuera de la carátula $size", region.contains(center, center))
            assertTrue(region.contains(size.width.toInt() - 6, size.height.toInt() / 2))
        }
    }

    @Test fun checkedListRowsScreenshot() {
        fun song(n: Int, title: String, artist: String) =
            Song("content://fixture/list-$n", title, artist, "Single", "Music", 180_000, 1, 1)
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            Column(Modifier.padding(16.dp)) {
                LibrarySongRow(song(1, "Alone", "Alan Walker"), current = false, enabled = true, checked = true) {}
                LibrarySongRow(song(2, "Faded", "Alan Walker"), current = false, enabled = true, checked = false) {}
                LibrarySongRow(song(3, "Darkside", "Alan Walker"), current = false, enabled = true, compact = true,
                    checked = true) {}
                LibrarySongRow(song(4, "On My Way", "Alan Walker"), current = false, enabled = true, compact = true,
                    checked = false) {}
            }
        } } }
        onView(isRoot()).captureRoboImage("build/screenshots/stone-selection-list.png")
    }
}
