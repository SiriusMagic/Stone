package com.zirakusa.stone.enjambre

import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.activity.SystemBarStyle

class MainActivity : ComponentActivity() {
    private val enjambre: Enjambre by viewModels()
    private var luego: (() -> Unit)? = null
    private val pide = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val sigue = luego
        luego = null
        // La ubicación aproximada es opcional: basta con las que de verdad usa la radio.
        if (permisos(Build.VERSION.SDK_INT).all { p -> it[p] != false || p.endsWith("COARSE_LOCATION") }) sigue?.invoke() else enjambre.sinPermiso()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC
        setContent { Todo(enjambre) { sigue -> luego = sigue; pide.launch(permisos(Build.VERSION.SDK_INT).toTypedArray()) } }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) enjambre.seVa()
    }
}
