package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.zirakusa.stone.core.GenreOrder
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.library.LibraryViewState
import com.zirakusa.stone.nativeapp.ui.components.StoneGlyph
import com.zirakusa.stone.nativeapp.ui.components.StoneIconButton

/** The orders of «Géneros»: by name either way, or by how many songs each genre has. */
private val genreOrders = listOf(
    Triple(GenreOrder.By.NAME, false, R.string.genre_sort_name),
    Triple(GenreOrder.By.NAME, true, R.string.genre_sort_name_reverse),
    Triple(GenreOrder.By.COUNT, true, R.string.genre_sort_most),
    Triple(GenreOrder.By.COUNT, false, R.string.genre_sort_least),
)

/** The sort button next to «N géneros». */
@Composable fun GenreSortButton() = Box {
    var open by remember { mutableStateOf(false) }
    StoneIconButton(StoneGlyph.Sort, stringResource(R.string.sort), { open = true })
    DropdownMenu(open, { open = false }) {
        genreOrders.forEach { (by, descending, label) ->
            val chosen = LibraryViewState.genreBy == by && LibraryViewState.genreDescending == descending
            DropdownMenuItem({ Text(stringResource(label)) }, {
                LibraryViewState.genreBy = by; LibraryViewState.genreDescending = descending; open = false
            }, trailingIcon = { if (chosen) Icon(Icons.Default.Check, null) })
        }
    }
}
