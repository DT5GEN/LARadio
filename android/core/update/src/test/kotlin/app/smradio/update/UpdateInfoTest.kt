package app.smradio.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** update.json: what is believed of it. */
class UpdateInfoTest {
    private val sha = "a".repeat(64)
    private val base = "https://github.com/DT5GEN/LARadio/releases/download/v0.8.0/"
    private fun file(url: String = base + "SantaMonicaRadio-0.8.0-900.apk", size: Any = 61_000_000, sum: String = sha) = """{"url":"$url","size":$size,"sha256":"$sum"}"""
    private fun json(code: Any = 900, version: String = "0.8.0", usual: String = file(), old: String = file(base + "SantaMonicaRadio-0.8.0-900-old-phones.apk"), news: String = """{"en":["New"],"ru":["Новое","Ещё"]}""") =
        """{"schemaVersion":1,"version":"$version","versionCode":$code,"date":"2026-12-30","files":{"usual":$usual,"oldPhones":$old},"news":$news}"""

    @Test fun `what came out is read`() {
        val u = UpdateInfo.parse(json())!!
        assertEquals("0.8.0", u.version)
        assertEquals(900L, u.versionCode)
        assertEquals(61_000_000L, u.file(FileKind.USUAL).size)
        assertTrue(u.file(FileKind.OLD_PHONES).url.endsWith("-old-phones.apk"))
        assertEquals(sha, u.file(FileKind.USUAL).sha256)
    }

    @Test fun `the news are in the language of the app, else in English, else there are none`() {
        assertEquals(listOf("Новое", "Ещё"), UpdateInfo.parse(json())!!.news("ru"))
        assertEquals(listOf("New"), UpdateInfo.parse(json())!!.news("kk"))
        assertEquals(emptyList<String>(), UpdateInfo.parse(json(news = "{}"))!!.news("ru"))
        assertEquals(emptyList<String>(), UpdateInfo.parse(json(news = "7"))!!.news("ru"))
    }

    @Test fun `the news are short, whatever is in the file`() {
        val long = (1..20).joinToString(",") { "\"${"x".repeat(900)}\"" }
        val news = UpdateInfo.parse(json(news = """{"en":[$long]}"""))!!.news("en")
        assertEquals(UpdateInfo.NEWS_MOST, news.size)
        assertTrue(news.all { it.length <= UpdateInfo.LINE_MOST })
    }

    @Test fun `only files of our own releases`() {
        for (bad in listOf(
            "http://github.com/DT5GEN/LARadio/releases/download/v0.8.0/a.apk",
            "https://github.com.evil.example/DT5GEN/LARadio/releases/download/v0.8.0/a.apk",
            "https://github.com/OTHER/LARadio/releases/download/v0.8.0/a.apk",
            "https://github.com/DT5GEN/LARadio/releases/download/../../../evil/x/releases/download/v1/a.apk",
            "https://github.com/DT5GEN/LARadio/releases/download/v0.8.0/%2e%2e/a.apk",
            "https://github.com/DT5GEN/LARadio/releases/download/v0.8.0/a.apk?x=1",
            "https://github.com/DT5GEN/LARadio/releases/download/v0.8.0/a.zip",
            "https://user@github.com/DT5GEN/LARadio/releases/download/v0.8.0/a.apk",
            "",
        )) {
            assertNull(bad, UpdateInfo.parse(json(usual = file(bad))))
            assertNull(bad, UpdateInfo.parse(json(old = file(bad))))
        }
    }

    @Test fun `rubbish is no update`() {
        for (bad in listOf("", "<html>", "[]", "7", "{}", json(code = "\"x\""), json(code = 0), json(code = -5), json(version = "<b>9</b>"), json(version = ""),
            json(usual = "7"), json(usual = file(size = 0)), json(usual = file(size = "\"x\"")), json(usual = file(size = 3_000_000_000)), json(usual = file(sum = "abc")), json().replace("\"files\"", "\"x\""))) {
            assertNull(bad, UpdateInfo.parse(bad))
        }
    }

    @Test fun `an update has a higher version, and a higher build number too or the phone would not install it`() {
        fun newer(version: String, code: Long, than: String, mine: Long) = UpdateInfo.parse(json(code = code, version = version))!!.newerThan(than, mine)
        assertTrue(newer("0.8.0", 900, "0.7.0-899", 899))
        assertFalse("a build of the branch of this very version", newer("0.11.0", 999, "0.11.0-998", 998))
        assertFalse(newer("0.8.0", 900, "0.7.0", 900))
        assertFalse(newer("0.8.0", 900, "0.7.0", 901))
        assertFalse(newer("0.8.0", 900, "0.9.0-850", 850))
    }

    @Test fun `versions are compared as numbers`() {
        fun newer(version: String, than: String) = UpdateInfo.parse(json(version = version))!!.newerThan(than, 1)
        val line = listOf("0.9.1", "0.10.0", "0.11.0", "0.11.1", "1.0", "1.0.0.1")
        for ((i, a) in line.withIndex()) for ((k, b) in line.withIndex()) assertEquals("$a over $b", i > k, newer(a, "$b-7-dev"))
        assertFalse("the same, shorter", newer("1.0.0", "1.0"))
        assertTrue("without a version of one's own only the build number is left", newer("0.8.0", ""))
    }

    @Test fun `the file is of the kind that is installed`() {
        assertEquals(FileKind.USUAL, FileKind.of(listOf("lib/arm64-v8a/libx.so", "classes.dex")))
        assertEquals(FileKind.OLD_PHONES, FileKind.of(listOf("lib/arm64-v8a/libx.so", "lib/armeabi-v7a/libx.so")))
    }

    @Test fun `it is kept and read back`() {
        val text = json()
        assertEquals(UpdateInfo.parse(text), UpdateInfo.parse(UpdateInfo.parse(text)!!.source))
    }
}
