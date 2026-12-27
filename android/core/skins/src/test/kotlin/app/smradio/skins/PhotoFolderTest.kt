package app.smradio.skins

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The folder of photo copies: it survives being deleted under the running app and does not grow without end. */
class PhotoFolderTest {
    @get:Rule val temp = TemporaryFolder()

    private val dir by lazy { File(temp.root, "skins") }
    private var now = 1_000_000L
    private fun folder(maxBytes: Long = Long.MAX_VALUE) = PhotoFolder(dir, maxBytes) { now }
    private fun bytes(n: Int) = ByteArray(n) { 7 }

    private fun names() = dir.list().orEmpty().toSet()

    @Test fun `a stored photo is found again`() {
        val folder = folder()
        val file = folder.put("a.jpg", bytes(10))
        assertEquals(file, folder.get("a.jpg"))
        assertArrayEquals(bytes(10), file.readBytes())
    }

    @Test fun `nothing is found before it is stored`() = assertNull(folder().get("a.jpg"))

    @Test fun `an empty file does not count as a photo`() {
        dir.mkdirs()
        File(dir, "a.jpg").writeBytes(ByteArray(0))
        assertNull(folder().get("a.jpg"))
    }

    @Test fun `the folder is made again when the system has deleted it`() {
        val folder = folder()
        folder.put("a.jpg", bytes(10))
        dir.deleteRecursively()
        assertNull(folder.get("a.jpg"))
        assertTrue(folder.put("b.jpg", bytes(10)).isFile)
    }

    @Test fun `over the limit the photos not used for longest go first`() {
        val folder = folder(maxBytes = 25)
        folder.put("a.jpg", bytes(10))
        now += 10_000
        folder.put("b.jpg", bytes(10))
        now += 10_000
        folder.get("a.jpg")
        now += 10_000
        folder.put("c.jpg", bytes(10))
        assertEquals(setOf("a.jpg", "c.jpg"), names())
    }

    @Test fun `a liked photo is never deleted to make room`() {
        val folder = PhotoFolder(dir, 25, kept = { setOf("a.jpg") }) { now }
        for (name in listOf("a.jpg", "b.jpg", "c.jpg", "d.jpg")) {
            folder.put(name, bytes(10))
            now += 10_000
        }
        assertEquals(setOf("a.jpg", "d.jpg"), names())
    }

    @Test fun `the photo just stored stays even when it alone is over the limit`() {
        val folder = folder(maxBytes = 5)
        folder.put("a.jpg", bytes(4))
        folder.put("b.jpg", bytes(10))
        assertEquals(setOf("b.jpg"), names())
    }

    @Test fun `storing a photo again leaves no temporary files`() {
        val folder = folder()
        folder.put("a.jpg", bytes(10))
        folder.put("a.jpg", bytes(12))
        assertEquals(setOf("a.jpg"), names())
        assertEquals(12L, File(dir, "a.jpg").length())
    }

    @Test fun `looking whether a photo is here does not count as using it`() {
        val folder = folder()
        val file = folder.put("a.jpg", bytes(10))
        now += 60_000
        assertEquals(file, folder.peek("a.jpg"))
        assertEquals(1_000_000L, file.lastModified())
        assertNull(folder.peek("b.jpg"))
    }
}
