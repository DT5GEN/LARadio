package app.smradio.display

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import app.smradio.RadioActivity
import app.smradio.skins.AppIcon
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The entries of the app on the home screen. A shortcut there remembers the name of the entry: the one of the versions
 * before, app.smradio.MainActivity, must stay, or the shortcut goes with the update.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LauncherIconTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val pm = context.packageManager

    /** what a launcher finds: the entry and the screen it opens */
    private fun entries() = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName), 0)
        .map { it.activityInfo.name to it.activityInfo.targetActivity }

    private val screen = RadioActivity::class.java.name

    @Test fun `after an update the entry of the versions before is there, alone`() {
        assertEquals(listOf("app.smradio.MainActivity" to screen), entries())
        LauncherIcon(context).check()
        assertEquals(listOf("app.smradio.MainActivity" to screen), entries())
        assertEquals(AppIcon.SUNSET, LauncherIcon(context).icon)
    }

    @Test fun `each icon is one entry to the same screen, there and back`() {
        LauncherIcon(context).set(AppIcon.NIGHT)
        assertEquals(listOf("app.smradio.NightIcon" to screen), entries())
        assertEquals("kept", AppIcon.NIGHT, LauncherIcon(context).icon)
        LauncherIcon(context).set(AppIcon.SUNSET)
        assertEquals(listOf("app.smradio.MainActivity" to screen), entries())
    }

    @Test fun `a choice restored on another phone is applied, two entries become one`() {
        context.getSharedPreferences("app-icon", Context.MODE_PRIVATE).edit { putString("icon", "NIGHT") }
        LauncherIcon(context).check()
        assertEquals(listOf("app.smradio.NightIcon" to screen), entries())
        pm.setComponentEnabledSetting(ComponentName(context.packageName, "app.smradio.MainActivity"), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        assertEquals(2, entries().size)
        LauncherIcon(context).check()
        assertEquals(listOf("app.smradio.NightIcon" to screen), entries())
    }

    @Test fun `the voice search does not depend on the icon`() {
        for (i in AppIcon.entries) {
            LauncherIcon(context).set(i)
            val found = pm.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(context.packageName), PackageManager.MATCH_DEFAULT_ONLY)
            assertEquals(listOf(screen), found.map { it.activityInfo.name })
        }
    }
}
