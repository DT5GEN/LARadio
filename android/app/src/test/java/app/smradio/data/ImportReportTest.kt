package app.smradio.data

import app.smradio.R
import app.smradio.text.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The report shown after pasting links on the hidden routing screen. */
class ImportReportTest {
    private fun UiText.ids(): String = resolve { id, args -> "[$id]" + args.joinToString(",") }

    @Test fun `text without links says so`() =
        assertEquals(UiText.res(R.string.proxy_import_none), ProxyRouter.ImportReport(0, 0, 0, emptyList(), emptyList()).text())

    @Test fun `added, duplicate and failed counts are listed`() {
        val t = ProxyRouter.ImportReport(4, 2, 1, listOf(UiText.Raw("vless://…abc: bad")), emptyList()).text().ids()
        assertTrue(t.contains("[${R.string.proxy_import_added}]2"))
        assertTrue(t.contains("[${R.string.proxy_import_duplicates}]1"))
        assertTrue(t.contains("[${R.string.proxy_import_failed}]1"))
        assertTrue(t.contains("vless://…abc: bad"))
    }

    @Test fun `nothing added is reported as a failure`() =
        assertTrue(ProxyRouter.ImportReport(1, 0, 1, emptyList(), emptyList()).text().ids().startsWith("[${R.string.proxy_import_nothing}]"))
}
