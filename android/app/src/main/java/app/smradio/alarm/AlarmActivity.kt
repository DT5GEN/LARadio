package app.smradio.alarm

import app.smradio.text.LanguageChoice
import android.app.KeyguardManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.smradio.App
import app.smradio.debug.DebugLog
import app.smradio.display.DisplayPrefs
import app.smradio.ui.AlarmRingScreen
import app.smradio.ui.CrtFx
import app.smradio.ui.RetroTheme
import app.smradio.ui.UnderSystemBar
import app.smradio.ui.ThemePalette

/** The screen of the ring, over the lock screen. The ring itself is [AlarmService]: a turn of the phone does not touch it. */
class AlarmActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(LanguageChoice.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or if (Build.VERSION.SDK_INT < 27) WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON else 0)
        // the keys of the volume turn the alarm up and down, they do not switch it off
        volumeControlStream = AudioManager.STREAM_ALARM
        if ((application as App).unlocked) ThemePalette.current = DisplayPrefs(this).palette
        if (savedInstanceState == null) DebugLog.i(AlarmStore.TAG, "экран звонка открыт")
        setContent {
            val ring by AlarmRing.now.collectAsState()
            val shown = ring
            LaunchedEffect(shown == null) { if (shown == null) finish() }
            // back does not leave a ring that goes on
            BackHandler {}
            // the look the listener has chosen; before the phone is unlocked nobody knows it
            if ((application as App).unlocked) {
                val look by (application as App).container.settings.state.collectAsState()
                SideEffect { CrtFx.level = look.crt; CrtFx.band = CrtFx.on(look.crtBand); CrtFx.jumps = CrtFx.on(look.crtJumps) }
            }
            RetroTheme {
                if (shown != null) UnderSystemBar { AlarmRingScreen(
                    shown,
                    onSnooze = { AlarmService.tell(this, AlarmService.SNOOZE) },
                    onListen = ::listen,
                    onStop = { AlarmService.tell(this, AlarmService.STOP) },
                ) }
            }
        }
    }

    /** The player and the catalog can be read only after the phone has been unlocked once since its start. */
    private fun listen() {
        if ((application as App).unlocked) return AlarmService.tell(this, AlarmService.LISTEN)
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = AlarmService.tell(this@AlarmActivity, AlarmService.LISTEN)
        })
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) WindowCompat.getInsetsController(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
    }
}
