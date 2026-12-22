package com.zirakusa.stone.nativeapp.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.ScanFilter
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.scan.DeviceMediaAccess
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Ajustes › Escanear › «Ocultar audios cortos o pequeños» ([ScanFilter]): minimum duration and size. What it hides
 * goes to Archivos ocultos, where «Mostrar» brings a song back. Also `library_set_scan_filter`.
 */
@Composable internal fun ScanFilterSettings(store: StoneSettingsStore?) {
    var seconds by remember { mutableIntStateOf(store?.read()?.scanMinSeconds ?: 0) }
    var kb by remember { mutableIntStateOf(store?.read()?.scanMinKb ?: 0) }
    fun save() { store?.setScanFilter(seconds, kb); DeviceMediaAccess.reloadRequests.tryEmit(Unit) }
    SettingsGroup {
        Text(stringResource(R.string.scan_filter_title), fontWeight = FontWeight.SemiBold)
        Text(stringResource(R.string.scan_filter_hint), color = StonePalette.Muted, fontSize = 13.sp)
        Text(stringResource(R.string.scan_min_duration), Modifier.padding(top = 12.dp), color = StonePalette.Muted)
        Choices((ScanFilter.durationChoicesSeconds + seconds).distinct().sorted(), seconds, { "$it s" }) { seconds = it; save() }
        Text(stringResource(R.string.scan_min_size), Modifier.padding(top = 8.dp), color = StonePalette.Muted)
        Choices((ScanFilter.sizeChoicesKb + kb).distinct().sorted(), kb, { "$it KB" }) { kb = it; save() }
    }
}

@Composable private fun Choices(values: List<Int>, selected: Int, label: (Int) -> String, pick: (Int) -> Unit) {
    val off = stringResource(R.string.scan_filter_off)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { value ->
            FilterChip(selected = value == selected, onClick = { pick(value) },
                label = { Text(if (value == 0) off else label(value)) })
        }
    }
}
