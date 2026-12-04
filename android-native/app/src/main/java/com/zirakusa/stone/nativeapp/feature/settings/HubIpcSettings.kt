package com.zirakusa.stone.nativeapp.feature.settings

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.automation.ipc.HubIpc
import com.zirakusa.stone.nativeapp.automation.ipc.HubLog
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

// Package of Arka (Gateway Hub); «Ir al Hub» opens it when it is installed.
private const val ARKA_PACKAGE = "com.zirakusa.gatewayhub"

/**
 * Ajustes › «Conexión IPC con Gateway Hub» (FAMILIA.md §3): the one switch, the channel's locks, «Ir al Hub» and the
 * last calls. The same page as the `familia` module's, drawn with Stone's own settings parts.
 */
@Composable internal fun HubIpcSettings() {
    val context = LocalContext.current
    Text(stringResource(R.string.hub_ipc_intro), Modifier.padding(top = 8.dp), color = StonePalette.Muted, fontSize = 15.sp)
    SettingsGroup {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(stringResource(R.string.hub_ipc_title), fontWeight = FontWeight.SemiBold)
                Text(stringResource(if (HubIpc.enabled) R.string.hub_ipc_on else R.string.hub_ipc_off), color = StonePalette.Muted, fontSize = 13.sp)
            }
            Switch(HubIpc.enabled, HubIpc::enable)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(StonePalette.Yellow.copy(alpha = .16f)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.VerifiedUser, null, Modifier.size(22.dp), tint = StonePalette.Yellow)
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(stringResource(R.string.hub_ipc_secure), fontSize = 16.sp)
                Text(stringResource(R.string.hub_ipc_secure_hint), fontSize = 13.sp, color = StonePalette.Muted)
            }
        }
        Button({
            val open = context.packageManager.getLaunchIntentForPackage(ARKA_PACKAGE)
            if (open != null) context.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else Toast.makeText(context, R.string.hub_ipc_no_arka, Toast.LENGTH_LONG).show()
        }, Modifier.fillMaxWidth().padding(top = 4.dp), shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StonePalette.Yellow, contentColor = Color.Black)) {
            Text(stringResource(R.string.hub_ipc_go), fontWeight = FontWeight.Bold)
        }
    }
    Text(stringResource(R.string.hub_ipc_activity), color = StonePalette.Yellow, fontWeight = FontWeight.Black,
        modifier = Modifier.padding(top = 22.dp, bottom = 6.dp))
    val log = remember(HubIpc.enabled) { recentCalls() }
    if (log.isEmpty()) Text(stringResource(R.string.hub_ipc_none), color = StonePalette.Muted, fontSize = 14.sp)
    log.forEach { e ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(e.what.ifBlank { "—" }, fontSize = 15.sp)
                Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.at)), fontSize = 12.sp, color = StonePalette.Muted)
            }
            Text(if (e.status == 200) "${e.ms} ms" else stringResource(R.string.hub_ipc_denied), fontSize = 13.sp,
                color = if (e.status == 200) StonePalette.Muted else StonePalette.Danger)
        }
    }
}

private class LogLine(val at: Long, val what: String, val status: Int, val ms: Long)

private fun recentCalls(): List<LogLine> = runCatching {
    val log = JSONObject(HubLog.json()).getJSONArray("log")
    (0 until minOf(log.length(), 8)).map { log.getJSONObject(it) }.map { LogLine(it.optLong("at"), it.optString("what"), it.optInt("status"), it.optLong("ms")) }
}.getOrDefault(emptyList())
