package com.zirakusa.stone.nativeapp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.feature.library.components.BubbleHost
import com.zirakusa.stone.nativeapp.feature.library.components.BubbleRules as R
import com.zirakusa.stone.nativeapp.feature.library.components.BubbleState
import com.zirakusa.stone.nativeapp.feature.library.components.LibrarySongRow
import com.zirakusa.stone.nativeapp.feature.library.components.LocalBubbles
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BubblesTest {
    @get:Rule val compose = createComposeRule()
    private val row = Rect(0f, 100f, 800f, 200f)

    @Test fun bubblesAreBornInTheRowRiseAndPop() {
        val all = R.of(row, 26, 2f, seed = 7)
        assertEquals(all, R.of(row, 26, 2f, seed = 7))
        for (b in all) {
            assertTrue(row.contains(b.from))
            assertNull("aún no nace", R.at(b, b.bornMs - 1f))
            var last = Float.MAX_VALUE
            for (step in 0..19) {
                val f = R.at(b, b.bornMs + b.lifeMs * step / 20f)!!
                assertTrue("sube", f.center.y <= last); last = f.center.y
                assertTrue(f.alpha in 0f..1f); assertTrue(f.pop in 0f..1f)
            }
            assertNull("ya estalló", R.at(b, R.TOTAL_MS + 1f))
        }
    }

    @Test fun theRowFadesAndManyRowsDoNotMeanMoreWork() {
        assertEquals(1f, R.rowAlpha(0f), 0f); assertEquals(0f, R.rowAlpha(R.DISSOLVE_MS), 0f); assertEquals(0f, R.rowAlpha(9_999f), 0f)
        for (rows in 1..100) assertTrue(R.perRow(rows) in 1..R.PER_ROW && R.perRow(rows) * rows <= R.MOST)
        assertEquals(0, R.perRow(0))
    }

    private fun song(n: Int) = Song("content://fixture/$n", "Canción número $n", "Artista", "Álbum", "Music", 180_000, 1, 1)

    @Test fun deletedRowsTurnIntoBubblesAndDisappear() {
        val state = BubbleState(); val songs = mutableStateListOf(song(1), song(2), song(3), song(4), song(5))
        var deletions = 0
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) { CompositionLocalProvider(LocalBubbles provides state) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.padding(top = 220.dp, start = 16.dp, end = 16.dp)) { songs.forEach { LibrarySongRow(it, false, true) {} } }
                BubbleHost(state)
            }
        } } } }
        compose.waitForIdle(); compose.mainClock.autoAdvance = false
        val chosen = listOf(songs[1], songs[2])
        compose.runOnUiThread { state.start(chosen) { deletions++; songs.removeAll(chosen) }; Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(240)
        assertEquals("todavía no", 0, deletions)
        val alpha = state.alphaOf(chosen[0].id); assertTrue("$alpha", alpha in .1f.. .9f); assertEquals(1f, state.alphaOf(songs[0].id), 0f)
        compose.onRoot().captureRoboImage("build/screenshots/stone-bubbles-1.png")
        compose.mainClock.advanceTimeBy(260)
        assertEquals("se borra una sola vez", 1, deletions)
        compose.onNodeWithText("Canción número 2").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/screenshots/stone-bubbles-2.png")
        compose.mainClock.advanceTimeBy(1000)
        assertEquals(1, deletions); assertEquals(1f, state.alphaOf(chosen[0].id), 0f)
        compose.onRoot().captureRoboImage("build/screenshots/stone-bubbles-3.png")
    }

    @Test fun offScreenItDeletesAtOnce() {
        var deletions = 0
        BubbleState().start(listOf(song(9))) { deletions++ }
        assertEquals(1, deletions)
    }
}
