package app.smradio.debug

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager

/** Why the app closed last time, as Android remembers it: one line in the log, and an offer to send a report after a crash. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PreviousExitsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun exit(reason: Int, at: Long, description: String? = "why") = shadowOf(app.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
        ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder()
            .setProcessName(app.packageName).setReason(reason).setTimestamp(at).setStatus(1).setDescription(description).setRss(2048).setImportance(400).build(),
    )

    @After fun clean() = CrashReports.dismiss(app)

    @Test fun `a crash is offered as a report once`() {
        exit(ApplicationExitInfo.REASON_CRASH, at = 1_000)
        PreviousExits(app).log()
        assertTrue(CrashReports.pending(app)!!.startsWith("Прошлый запуск закончился аварийно: CRASH (Java)"))
        CrashReports.dismiss(app)
        PreviousExits(app).log()
        assertNull(CrashReports.pending(app))
    }

    @Test fun `an ordinary end offers nothing`() {
        exit(ApplicationExitInfo.REASON_USER_REQUESTED, at = 2_000)
        exit(ApplicationExitInfo.REASON_LOW_MEMORY, at = 3_000)
        PreviousExits(app).log()
        assertNull(CrashReports.pending(app))
    }

    @Test fun `the line names the reason, the memory and the importance`() {
        val line = ExitRecord(ApplicationExitInfo.REASON_LOW_MEMORY, 0, 9, null, rssKb = 3072, importance = 400).line()
        assertTrue(line, line.startsWith("прошлый процесс завершён "))
        assertTrue(line, line.endsWith(" · LOW_MEMORY (убито из-за нехватки памяти) · статус 9 · — · память 3 МБ · важность 400"))
    }

    @Test fun `what is an error in the log and what is worth a report`() {
        fun record(reason: Int) = ExitRecord(reason, 0, 0, "", 0, 0)
        assertTrue(record(ApplicationExitInfo.REASON_LOW_MEMORY).bad)
        assertFalse(record(ApplicationExitInfo.REASON_LOW_MEMORY).worthReport)
        assertTrue(record(ApplicationExitInfo.REASON_ANR).worthReport && record(ApplicationExitInfo.REASON_ANR).hasTrace)
        assertFalse(record(ApplicationExitInfo.REASON_CRASH).hasTrace)
        assertFalse(record(ApplicationExitInfo.REASON_USER_REQUESTED).bad)
        // an update of the app, as on the phone 20.12
        assertTrue(" · код 16 · " in record(16).line())
    }

    @Test fun `of a native trace the readable words are kept`() {
        val trace = byteArrayOf(0, 1) + "libxray.so".toByteArray() + byteArrayOf(7) + "short".toByteArray() + byteArrayOf(0) + "SIGSEGV at main".toByteArray()
        assertEquals("libxray.so | SIGSEGV at main", ExitRecord.readable(trace))
    }
}
