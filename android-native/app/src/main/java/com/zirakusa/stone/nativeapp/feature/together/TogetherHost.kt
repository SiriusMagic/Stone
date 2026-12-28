package com.zirakusa.stone.nativeapp.feature.together

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.playback.together.Together
import com.zirakusa.stone.nativeapp.playback.together.TogetherPhase
import com.zirakusa.stone.nativeapp.playback.together.TogetherProblem
import com.zirakusa.stone.nativeapp.playback.together.togetherPermissions
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Une la hoja de «Escuchar juntos» con [Together] y pide los permisos justo al empezar. */
@Composable internal fun TogetherHost(songs: List<Song>) {
    val context = LocalContext.current
    val screen by Together.screen.collectAsStateWithLifecycle()
    var asked by remember { mutableStateOf<TogetherPhase?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        val what = asked; asked = null
        when {
            what == null -> Unit
            answers.isNotEmpty() && granted(context) -> Together.start(context, what == TogetherPhase.HOST)
            else -> Together.problem(TogetherProblem.NO_PERMISSION)
        }
    }
    val begin: (TogetherPhase) -> Unit = { what ->
        if (granted(context)) Together.start(context, what == TogetherPhase.HOST)
        else { asked = what; launcher.launch(togetherPermissions(Build.VERSION.SDK_INT).toTypedArray()) }
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Together.sweep(context) } }
    val wanted = Together.wanted
    LaunchedEffect(wanted) { if (wanted != null) { Together.wanted = null; begin(wanted) } }
    if (!Together.sheet) return
    // Con la hoja abierta, otros pueden encontrar este teléfono; cerrada y con gente dentro, ya no.
    DisposableEffect(screen.phase == TogetherPhase.HOST) {
        Together.door(true)
        onDispose { if (Together.screen.value.group.phones.size > 1) Together.door(false) }
    }
    TogetherSheet(screen, songs, begin) { Together.sheet = false }
}

private fun granted(context: Context) = togetherPermissions(Build.VERSION.SDK_INT).all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

/** Mientras dura, una franja arriba: con cuántos, qué suena, y un toque para volver a la hoja. */
@Composable internal fun TogetherStrip() {
    val screen by Together.screen.collectAsStateWithLifecycle()
    if (!screen.active) return
    val phones = screen.group.phones.size.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().background(StonePalette.Yellow.copy(alpha = .16f))
        .clickable(role = Role.Button) { Together.sheet = true }.heightIn(min = 44.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Groups, null, Modifier.size(20.dp), tint = StonePalette.Yellow)
        val title = screen.group.now?.title?.takeIf { !screen.group.host }
        Text(stringResource(R.string.together) + " · " + (title ?: pluralStringResource(R.plurals.together_phones, phones, phones)),
            Modifier.weight(1f).padding(horizontal = 10.dp), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
