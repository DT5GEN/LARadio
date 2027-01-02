package app.smradio.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** The way of an update from "is there one" to the hands of the system (D-231). */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdaterTest {
    @get:Rule val folder = TemporaryFolder()

    private val apk = ByteArray(300_000) { (it * 31).toByte() }
    private val sum = File.createTempFile("apk", null).run { writeBytes(apk); FileCheck.sha256(this).also { delete() } }
    private val url = "https://github.com/DT5GEN/LARadio/releases/download/v0.8.0/SantaMonicaRadio-0.8.0-900.apk"
    private fun json(code: Long = 900, sha: String = sum, version: String = "0.8.0") =
        """{"version":"$version","versionCode":$code,"files":{"usual":{"url":"$url","size":${apk.size},"sha256":"$sha"},"oldPhones":{"url":"${url.replace(".apk", "-old-phones.apk")}","size":5,"sha256":"$sha"}},"news":{"en":["New"]}}"""

    private class Store : UpdateStore {
        override var on = true
        override var looked = 0L
        override var later = 0L
        override var known: String? = null
        override var installing = 0L
    }

    private class Phone : UpdatePhone {
        override var version = "0.7.0"
        override val mine = Installed("app.smradio", 829, setOf("key"))
        override fun kind() = FileKind.USUAL
        var isOnline = true
        var isUnmetered = true
        var space = 1_000_000_000L
        var inside: Installed? = Installed("app.smradio", 900, setOf("key"))
        var allowed = true
        var why: InstallHold? = null
        var sounds = false
        var isSeen = true
        val installed = mutableListOf<File>()
        override fun online() = isOnline
        override fun unmetered() = isUnmetered
        override fun free() = space
        override fun appIn(file: File) = inside
        override fun mayInstall() = allowed
        override fun hold() = why
        override fun plays() = sounds
        override fun seen() = isSeen
        override fun install(file: File, size: Long) { installed += file }
    }

    /** GitHub: answers with the parts asked for; [breaks]: after how many bytes each of the next answers breaks off. */
    private inner class Net : Interceptor {
        var info: String? = json()
        val asked = mutableListOf<String?>()
        val breaks = ArrayDeque<Int>()
        var code: Int? = null
        override fun intercept(chain: Interceptor.Chain): Response {
            val r = chain.request()
            if (r.url.toString().endsWith("update.json")) return info?.let { answer(r, 200, it.toByteArray().toResponseBody()) } ?: throw IOException("no net")
            assertEquals(url, r.url.toString())
            asked += r.header("Range")
            code?.let { return answer(r, it, ByteArray(0).toResponseBody()) }
            val from = r.header("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            val part = apk.copyOfRange(from, apk.size)
            val a = answer(r, if (from > 0) 206 else 200, breaks.removeFirstOrNull()?.let { broken(part, it) } ?: part.toResponseBody())
            return if (from > 0) a.newBuilder().header("Content-Range", "bytes $from-${apk.size - 1}/${apk.size}").build() else a
        }

        private fun answer(r: Request, code: Int, body: ResponseBody) = Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("x").body(body).build()
        private fun broken(part: ByteArray, after: Int) = object : ResponseBody() {
            override fun contentType(): MediaType? = null
            override fun contentLength() = part.size.toLong()
            override fun source(): BufferedSource = object : ForwardingSource(Buffer().write(part, 0, after)) {
                override fun read(sink: Buffer, byteCount: Long): Long = super.read(sink, byteCount).also { if (it < 0) throw IOException("broken off") }
            }.buffer()
        }
    }

    private val store = Store()
    private val phone = Phone()
    private val net = Net()
    private var alive = 0
    private var now = 1_000_000_000_000L
    private fun TestScope.updater(enabled: Boolean = true) = Updater(
        OkHttpClient.Builder().addInterceptor(net).build(), store, phone, folder.root, this, StandardTestDispatcher(testScheduler), enabled = { enabled }, clock = { now }, keepAlive = { alive++ },
    )
    private fun TestScope.offered() = updater().also { it.lookNow(); advanceUntilIdle() }
    private fun files() = folder.root.listFiles().orEmpty().map { it.name }

    // ---- is there one

    @Test fun `a newer version is offered, and remembered over a restart`() = runTest {
        val u = updater()
        u.lookIfDue(); advanceUntilIdle()
        assertEquals("0.8.0", u.state.value.info?.version)
        assertEquals(now, store.looked)
        assertFalse("nothing opens by itself", u.state.value.open)
        assertTrue("nothing is downloaded by itself", net.asked.isEmpty())
        assertEquals("0.8.0", updater().state.value.info?.version)
    }

    @Test fun `the same or an older one is none`() = runTest {
        net.info = json(code = 829)
        val u = offered()
        assertNull(u.state.value.info)
        assertEquals(LookAnswer.NEWEST, u.state.value.answer)
        store.known = json(code = 829)
        assertNull("installed since", updater().state.value.info)
    }

    /** The listener had 0.11.0-998 from the branch, the release was 0.11.0-999. */
    @Test fun `the version that is installed is not offered again with another build number`() = runTest {
        phone.version = "0.8.0-829"
        val u = offered()
        assertNull(u.state.value.info)
        assertFalse(u.state.value.sign)
        assertFalse(u.state.value.open)
        assertEquals(LookAnswer.NEWEST, u.state.value.answer)
        assertNull(store.known)
    }

    @Test fun `what was kept of this version by an app that compared builds is forgotten`() = runTest {
        phone.version = "0.8.0-829"
        store.known = json()
        val u = updater()
        assertNull(u.state.value.info)
        assertNull(u.state.value.fresh)
        assertNull(store.known)
    }

    @Test fun `after the update what is new is told once`() = runTest {
        store.known = json(code = 829)
        val u = updater()
        assertEquals(829L, u.state.value.fresh?.versionCode)
        assertNull("it is not offered", u.state.value.info)
        // a look at the page, which has the same version, does not take it away
        net.info = json(code = 829)
        u.lookNow(); advanceUntilIdle()
        assertEquals(829L, updater().state.value.fresh?.versionCode)
        u.read()
        assertNull(u.state.value.fresh)
        assertNull(updater().state.value.fresh)
    }

    @Test fun `a newer one that is known is not lost by reading what is new`() = runTest {
        store.known = json(code = 829)
        val u = updater()
        net.info = json()
        u.lookNow(); advanceUntilIdle()
        u.read()
        assertEquals(900L, updater().state.value.info?.versionCode)
    }

    @Test fun `once a day, and never when switched off`() = runTest {
        val u = updater()
        u.lookIfDue(); advanceUntilIdle()
        net.info = json(code = 901)
        u.lookIfDue(); advanceUntilIdle()
        assertEquals(900L, u.state.value.info?.versionCode)
        now += 24 * 3_600_000L
        u.lookIfDue(); advanceUntilIdle()
        assertEquals(901L, u.state.value.info?.versionCode)
        u.setOn(false)
        assertFalse(u.state.value.sign)
        now += 24 * 3_600_000L
        net.info = json(code = 902)
        u.lookIfDue(); advanceUntilIdle()
        assertEquals(901L, u.state.value.info?.versionCode)
    }

    @Test fun `no net - silent by itself, in words by the button`() = runTest {
        net.info = null
        val u = updater()
        u.lookIfDue(); advanceUntilIdle()
        assertNull(u.state.value.answer)
        assertEquals("not counted as looked", 0L, store.looked)
        u.lookNow(); advanceUntilIdle()
        assertEquals(LookAnswer.NO_ANSWER, u.state.value.answer)
        phone.isOnline = false
        u.lookNow(); advanceUntilIdle()
        assertEquals(LookAnswer.NO_NET, u.state.value.answer)
        net.info = "<html>"; phone.isOnline = true
        u.lookNow(); advanceUntilIdle()
        assertEquals(LookAnswer.NO_ANSWER, u.state.value.answer)
    }

    @Test fun `a build of ours asks nobody`() = runTest {
        val u = updater(enabled = false)
        u.lookIfDue(); u.lookNow(); advanceUntilIdle()
        assertEquals(LookAnswer.OFF, u.state.value.answer)
        assertNull(u.state.value.info)
    }

    @Test fun `a made-up update leaves nothing when it is switched off`() = runTest {
        val u = offered()
        u.forget()
        assertFalse(u.state.value.sign)
        assertFalse(u.state.value.open)
        assertNull(store.known)
        store.known = json()
        assertNull("nor does a debug build show what an earlier one knew", updater(enabled = false).state.value.info)
    }

    @Test fun `the button opens the window at once, LATER closes it and stills the sign for a day`() = runTest {
        val u = offered()
        assertTrue(u.state.value.open)
        assertTrue(u.state.value.moves)
        u.later()
        assertFalse(u.state.value.open)
        assertTrue("it stays", u.state.value.sign)
        assertFalse(u.state.value.moves)
        now += 24 * 3_600_000L
        u.lookIfDue(); advanceUntilIdle()
        assertTrue(u.state.value.moves)
    }

    // ---- the download

    @Test fun `it is downloaded, checked and handed to the system`() = runTest {
        val u = offered()
        u.go(); advanceUntilIdle()
        assertEquals(1, phone.installed.size)
        assertTrue(phone.installed[0].readBytes().contentEquals(apk))
        assertEquals(UpdateStage.INSTALLING, u.state.value.stage)
        assertEquals(900L, store.installing)
        assertEquals(1, alive)
    }

    @Test fun `broken off, it goes on from there`() = runTest {
        net.breaks += listOf(100_000, 50_000)
        val u = offered()
        u.go(); advanceUntilIdle()
        assertEquals(listOf(null, "bytes=100000-", "bytes=150000-"), net.asked)
        assertTrue(phone.installed.single().readBytes().contentEquals(apk))
    }

    @Test fun `after many breaks it waits for the listener and keeps what it has`() = runTest {
        repeat(50) { net.breaks += if (it == 0) 1000 else 0 }
        val u = offered()
        u.go(); advanceUntilIdle()
        assertEquals(UpdateStage.OFFER, u.state.value.stage)
        assertEquals(UpdateProblem.NET, u.state.value.problem)
        assertEquals(1000L, folder.root.listFiles()!!.single().length())
        net.breaks.clear()
        u.go(); advanceUntilIdle()
        assertEquals("bytes=1000-", net.asked.last())
        assertEquals(1, phone.installed.size)
    }

    @Test fun `begun by Wi-Fi it does not go on by paid megabytes unasked`() = runTest {
        net.breaks += 1000
        val u = offered()
        u.go(); runCurrent()
        phone.isUnmetered = false
        advanceUntilIdle()
        assertEquals(UpdateProblem.METERED, u.state.value.problem)
        assertEquals(1, net.asked.size)
        u.go(); advanceUntilIdle()
        assertEquals("the press is a yes", 1, phone.installed.size)
    }

    @Test fun `cancelled - no file is left`() = runTest {
        net.breaks += 1000
        val u = offered()
        u.go(); runCurrent()
        assertEquals(UpdateStage.LOADING, u.state.value.stage)
        u.cancel(); advanceUntilIdle()
        assertEquals(UpdateStage.OFFER, u.state.value.stage)
        assertNull(u.state.value.problem)
        assertEquals(emptyList<String>(), files())
        assertTrue(phone.installed.isEmpty())
    }

    @Test fun `no room - nothing is begun`() = runTest {
        phone.space = 1000
        val u = offered()
        u.go(); advanceUntilIdle()
        assertEquals(UpdateProblem.NO_SPACE, u.state.value.problem)
        assertTrue(net.asked.isEmpty())
    }

    @Test fun `the file is gone from the page`() = runTest {
        net.code = 404
        val u = offered()
        u.go(); advanceUntilIdle()
        assertEquals(UpdateProblem.SERVER, u.state.value.problem)
    }

    @Test fun `a file of an earlier version is not kept`() = runTest {
        File(folder.root, "850.apk").writeText("old")
        val u = offered()
        u.go(); advanceUntilIdle()
        assertEquals(listOf("900.apk"), files())
    }

    // ---- the file

    @Test fun `a wrong file is deleted and said so`() = runTest {
        for ((inside, problem) in listOf(
            null to UpdateProblem.DAMAGED, Installed("com.evil", 900, setOf("key")) to UpdateProblem.WRONG_FILE,
            Installed("app.smradio", 829, setOf("key")) to UpdateProblem.WRONG_FILE, Installed("app.smradio", 900, setOf("x")) to UpdateProblem.OTHER_KEY,
        )) {
            phone.inside = inside
            val u = offered()
            u.go(); advanceUntilIdle()
            assertEquals(problem, u.state.value.problem)
            assertEquals(emptyList<String>(), files())
            assertTrue(phone.installed.isEmpty())
        }
        net.info = json(sha = "b".repeat(64))
        val u = offered()
        u.go(); advanceUntilIdle()
        assertEquals(UpdateProblem.DAMAGED, u.state.value.problem)
    }

    // ---- the install

    @Test fun `not during a recording nor before an alarm, later it is`() = runTest {
        for ((why, problem) in listOf(InstallHold.RECORDING to UpdateProblem.RECORDING, InstallHold.SHOW_SOON to UpdateProblem.SHOW_SOON, InstallHold.ALARM_SOON to UpdateProblem.ALARM_SOON)) {
            phone.why = why
            val u = offered()
            u.go(); advanceUntilIdle()
            assertEquals(UpdateStage.READY, u.state.value.stage)
            assertEquals(problem, u.state.value.problem)
            u.go(); advanceUntilIdle()
            assertTrue("the press does not go round it", phone.installed.isEmpty())
        }
        phone.why = null
        val u = offered()
        val asked = net.asked.size
        u.go(); advanceUntilIdle()
        assertEquals("the file is here already", asked, net.asked.size)
        assertEquals(1, phone.installed.size)
    }

    @Test fun `music plays or the app is not on screen - it waits for a press`() = runTest {
        phone.sounds = true
        val u = offered()
        u.go(); advanceUntilIdle()
        assertEquals(UpdateStage.READY, u.state.value.stage)
        assertNull(u.state.value.problem)
        assertTrue(phone.installed.isEmpty())
        u.go(); advanceUntilIdle()
        assertEquals("warned and pressed", 1, phone.installed.size)
    }

    @Test fun `the permission is asked for, on return it goes on`() = runTest {
        phone.allowed = false
        val u = offered()
        u.go(); advanceUntilIdle()
        assertEquals(UpdateStage.PERMISSION, u.state.value.stage)
        u.back(); advanceUntilIdle()
        assertEquals("not given", UpdateStage.PERMISSION, u.state.value.stage)
        phone.allowed = true
        u.back(); advanceUntilIdle()
        assertEquals(1, phone.installed.size)
    }

    @Test fun `every no of the system has its words`() = runTest {
        for ((status, problem, stage) in listOf(
            Triple(InstallAnswer.REFUSED, UpdateProblem.REFUSED, UpdateStage.READY), Triple(InstallAnswer.NO_SPACE, UpdateProblem.NO_SPACE, UpdateStage.READY),
            Triple(InstallAnswer.CONFLICT, UpdateProblem.OTHER_KEY, UpdateStage.OFFER), Triple(InstallAnswer.INVALID, UpdateProblem.DAMAGED, UpdateStage.OFFER),
            Triple(InstallAnswer.FAILED, UpdateProblem.FAILED, UpdateStage.READY),
        )) {
            val u = offered()
            u.go(); advanceUntilIdle()
            u.answered(status); advanceUntilIdle()
            assertEquals(problem, u.state.value.problem)
            assertEquals(stage, u.state.value.stage)
            assertEquals(0L, store.installing)
            assertEquals("a file that does not fit is not kept", stage == UpdateStage.READY, files().isNotEmpty())
        }
    }

    @Test fun `after the update the file goes and it is told once`() = runTest {
        store.installing = 829
        File(folder.root, "829.apk").writeText("x")
        val u = updater()
        assertEquals("0.7.0", u.done())
        assertEquals(emptyList<String>(), files())
        assertNull(u.done())
        store.installing = 900
        assertNull("another version came, by hand", u.done())
        assertNotNull(u)
    }
}
