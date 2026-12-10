package com.zirakusa.stone.nativeapp.feature.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.ui.graphics.vector.ImageVector

data class QuickActionDefinition(val id: String, val label: String, val description: String,
    val icon: ImageVector)

/**
 * "Herramientas rápidas": the sound modes and ANC, always in this order. Diagnóstico, Temporizador and
 * Modo MCP live only in Ajustes.
 */
object QuickActionRegistry {
    val definitions = listOf(
        QuickActionDefinition("audio_mode_battery", "Ahorro de batería",
            "Menor consumo y efectos reducidos", Icons.Outlined.BatterySaver),
        QuickActionDefinition("audio_mode_balanced", "Balanceado",
            "Ruta automática y equilibrio de calidad", Icons.Outlined.Balance),
        QuickActionDefinition("audio_mode_hifi", "Cine",
            "Calidad prioritaria y aceleración completa", Icons.Outlined.GraphicEq),
        QuickActionDefinition("audio_mode_sleepy", "Dormilón",
            "Volumen máximo al 10 % para dormir", Icons.Outlined.Bedtime),
        QuickActionDefinition("audio_mode_sports", "Deportes",
            "Concentración y calidad buena al moverse", Icons.Outlined.DirectionsRun),
        QuickActionDefinition("audio_anc", "ANC",
            "Cancelación de ruido con audífonos cableados (pronto)", Icons.Outlined.Headphones),
    )
}
