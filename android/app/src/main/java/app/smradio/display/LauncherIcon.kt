package app.smradio.display

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.edit
import app.smradio.debug.DebugLog
import app.smradio.skins.AppIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest

/** The icon on the home screen: one of the two entries of the manifest is on, both open the same screen. */
class LauncherIcon(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("app-icon", Context.MODE_PRIVATE)
    private val pm = app.packageManager

    /** the choice; it is applied when the app leaves the screen ([followScreen]) */
    var icon: AppIcon
        get() = AppIcon.of(prefs.getString("icon", null))
        set(i) { prefs.edit { putString("icon", i.name) } }

    /** The system closes the screen of an entry that is switched off, so the icon waits until nobody looks at it. */
    suspend fun followScreen(visible: StateFlow<Boolean>) = visible.collectLatest { onScreen ->
        if (onScreen) return@collectLatest
        // a turn of the phone takes the screen away for a moment too
        delay(AWAY_MS)
        check()
    }

    /** Exactly the chosen entry is on; anything else (a choice restored on another phone) is put right. */
    fun check() {
        try {
            for ((icon, on) in AppIcon.steps(AppIcon.entries.filter(::isOn).toSet(), icon)) {
                // as in the manifest where that is what is wanted
                val state = when {
                    on == (icon == AppIcon.SUNSET) -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    on -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                pm.setComponentEnabledSetting(entry(icon), state, PackageManager.DONT_KILL_APP)
                DebugLog.i("Icon", "иконка ${icon.name}: ${if (on) "включена" else "выключена"}")
            }
        } catch (t: Throwable) {
            DebugLog.w("Icon", "не удалось сменить иконку: ${t.message}")
        }
    }

    private companion object {
        const val AWAY_MS = 1_500L
    }

    private fun isOn(icon: AppIcon) = when (pm.getComponentEnabledSetting(entry(icon))) {
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.SUNSET
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        else -> false
    }

    private fun entry(icon: AppIcon) = ComponentName(app.packageName, when (icon) {
        // the name of the only screen of the versions before: the shortcuts on the home screen remember it
        AppIcon.SUNSET -> "app.smradio.MainActivity"
        AppIcon.NIGHT -> "app.smradio.NightIcon"
    })
}
