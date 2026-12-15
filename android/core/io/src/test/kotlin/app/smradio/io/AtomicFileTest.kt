package app.smradio.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import java.nio.file.Files

/** Saving a JSON file all at once: a crash mid-write leaves the old file, never half of the new one. */
class AtomicFileTest {
    private val dir = Files.createTempDirectory("atomic").toFile()

    @Test fun `a new file gets the text`() {
        val f = java.io.File(dir, "a.json")
        f.writeTextAtomically("{\"x\":1}")
        assertEquals("{\"x\":1}", f.readText())
    }

    @Test fun `an existing file is replaced and no temporary file is left`() {
        val f = java.io.File(dir, "b.json").apply { writeText("old") }
        f.writeTextAtomically("new")
        assertEquals("new", f.readText())
        assertFalse(java.io.File(dir, "b.json.tmp").exists())
    }

    @Test fun `when the file cannot be replaced at all the caller gets the error`() {
        val f = java.io.File(dir, "c.json").apply { mkdirs(); java.io.File(this, "inside").writeText("x") }
        try {
            f.writeTextAtomically("new")
            fail("an error was expected")
        } catch (_: java.io.IOException) {
        }
    }
}
