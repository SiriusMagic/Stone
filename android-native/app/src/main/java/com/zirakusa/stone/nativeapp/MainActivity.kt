package com.zirakusa.stone.nativeapp

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.zirakusa.stone.nativeapp.data.persistence.StoneLanguages
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.playback.diagnostics.AudioDiagnostics
import com.zirakusa.stone.nativeapp.playback.StonePlaybackService
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveSystemBarsController

@SuppressLint("RestrictedApi")
class MainActivity : ComponentActivity() {
    internal val immersiveSystemBars by lazy { ImmersiveSystemBarsController(this) }
    private var windowOrientation by mutableIntStateOf(Configuration.ORIENTATION_UNDEFINED)

    /** Volume keys drive Stone's own overlay; consuming them keeps Android's panel hidden. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val up = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
        if (up || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.action != KeyEvent.ACTION_DOWN) return true
            if (StonePlaybackService.handleVolumeKey(up)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun attachBaseContext(newBase: Context) {
        val language = runCatching {
            StoneSettingsStore(newBase).apply { adoptSystemLanguage() }.read().language
        }.getOrDefault("es")
        val configuration = Configuration(newBase.resources.configuration)
        // setLocale also sets the layout direction: Arabic, Hebrew, Persian, Urdu and Shahmukhi read right to left.
        configuration.setLocale(StoneLanguages.locale(language))
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        immersiveSystemBars.onUserInteraction()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        com.zirakusa.stone.nativeapp.data.persistence.CrashLog.install(this)
        super.onCreate(savedInstanceState)
        // ImmersiveSystemBarsController is the single owner of edge-to-edge and
        // system-bar visibility for the Activity and its Compose windows.
        // Seed the window policy before Compose draws the first frame so an
        // enabled global preference does not briefly expose system bars.
        val immersiveEnabled = runCatching {
            StoneSettingsStore(applicationContext).read().immersiveEnabled
        }.getOrDefault(true)
        immersiveSystemBars.attach(immersiveEnabled)
        windowOrientation = resources.configuration.orientation
        AudioDiagnostics.log(this, "MainActivity.onCreate", state = StonePlaybackService.diagnosticState(),
            includeSystemEffects = true)
        if (!com.zirakusa.stone.nativeapp.data.library.notifications.NewMusicOffer.handle(this, intent))
            com.zirakusa.stone.nativeapp.playback.ExternalOpen.handle(this, intent)
        com.zirakusa.stone.nativeapp.playback.ShuffleShortcut.publish(this)
        com.zirakusa.stone.nativeapp.playback.ShuffleShortcut.reportIfUsed(this, intent)
        setContent {
            val cascade = remember { com.zirakusa.stone.nativeapp.feature.library.components.TrashCascadeState() }
            CompositionLocalProvider(
                com.zirakusa.stone.nativeapp.feature.library.components.LocalTrashCascade provides cascade) {
                Box(Modifier.fillMaxSize()) {
                    com.zirakusa.stone.nativeapp.ui.StoneApp(windowOrientation = windowOrientation)
                    // Encima de toda la app, sin bloquear toques.
                    com.zirakusa.stone.nativeapp.feature.library.components.TrashCascadeHost(cascade)
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        com.zirakusa.stone.nativeapp.playback.ShuffleShortcut.reportIfUsed(this, intent)
        if (!com.zirakusa.stone.nativeapp.data.library.notifications.NewMusicOffer.handle(this, intent))
            com.zirakusa.stone.nativeapp.playback.ExternalOpen.handle(this, intent)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The manifest keeps the playback Activity alive while rotating. Push
        // the new orientation into Compose explicitly so the three-pane layout
        // is shown immediately instead of waiting for a process recreation.
        windowOrientation = newConfig.orientation
        immersiveSystemBars.onConfigurationChanged()
        AudioDiagnostics.log(this, "MainActivity.onConfigurationChanged(orientation=${newConfig.orientation})",
            state = StonePlaybackService.diagnosticState())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        immersiveSystemBars.onWindowFocusChanged(hasFocus)
        AudioDiagnostics.log(this, "MainActivity.onWindowFocusChanged($hasFocus)",
            state = StonePlaybackService.diagnosticState())
    }

    override fun onResume() {
        super.onResume()
        immersiveSystemBars.onResume()
        val before = AudioDiagnostics.capture(this, StonePlaybackService.diagnosticState())
        StonePlaybackService.syncWithAndroidVolume()
        AudioDiagnostics.log(this, "MainActivity.onResume", before,
            StonePlaybackService.diagnosticState())
    }

    override fun onPause() {
        AudioDiagnostics.log(this, "MainActivity.onPause", state = StonePlaybackService.diagnosticState())
        immersiveSystemBars.onPause()
        super.onPause()
    }

    override fun onStop() {
        AudioDiagnostics.log(this, "MainActivity.onStop", state = StonePlaybackService.diagnosticState())
        immersiveSystemBars.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        AudioDiagnostics.log(this, "MainActivity.onDestroy", state = StonePlaybackService.diagnosticState())
        immersiveSystemBars.dispose()
        super.onDestroy()
    }

}
