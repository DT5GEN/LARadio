package app.smradio.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every text a listener sees is in the resources, so it is in every language. The journal is in Russian: what goes to it
 * is told by the call it stands in or by the function that makes it.
 */
class NoRussianInCodeTest {
    private class Found(val function: String, val calls: List<String>, val line: Int, val text: String)

    private val journalCalls = Regex("""(DebugLog\.\w+|\blog\.\w+|\b(log|fail|UserError|LinkError|guarded|io|stop|error|restore|dropTapped|AlarmPlayer|busy|SocketTimeoutException))\($""")

    /** functions whose text goes only to the journal and to the report of a crash */
    private val journalFunctions = setOf(
        "AppContainer.debugHeader", "AiClient.ask", "AlarmStore.describe", "ProxyRouter.summary", "StationHealth.run", "CrashReports.saveFromExit",
        "CrashReports.saveJava", "DebugLog.export", "DebugLog.exportFiles", "DebugLog.init", "DebugLog.share", "PreviousExits.-", "PreviousExits.line", "PreviousExits.summary",
        "ScreenPolicy.decide", "AudioOutput.nameOf", "NetworkMonitor.describe", "OtherAudioWatcher.sayRefusal", "PlaybackAnalyticsLog.sayLost",
        "PlayerNames.playWhenReadyReason", "EqAudioProcessor.describe", "EqAudioProcessor.say", "RecVerify.describe", "RecVerify.probe",
        "TrackRecorder.back", "TrackRecorder.logPlace", "TrackRecorder.run", "ScheduleStore.describe", "LyricsScreen.show", "LyricsScreen.onPreScroll", "TailPump.pump",
        // the letter ё, to find a song written without it
        "SongMatch.plain", "RecSearch.plain",
    )

    @Test fun `no Russian text in the code beside the journal`() {
        val sources = listOf("src/main/java", "../xray/src/main/java", "../core").flatMap { root ->
            File(root).also { assertTrue(it.absolutePath, it.isDirectory) }.walkTopDown().filter { it.extension == "kt" && "test" !in it.invariantSeparatorsPath.split('/') }
        }
        assertTrue(sources.size > 200)
        val left = sources.flatMap { file ->
            Reader(file.readText()).found
                .filter { f -> f.calls.none { journalCalls.containsMatchIn(it) } && "${file.nameWithoutExtension}.${f.function}" !in journalFunctions }
                .map { "${file.name}:${it.line} (${it.function}) ${it.text}" }
        }
        assertEquals("", left.joinToString("\n"))
    }

    /** Reads Kotlin just so far as to tell a string from a comment and to know the calls it stands in. */
    private class Reader(private val s: String) {
        val found = ArrayList<Found>()
        private val calls = ArrayList<String>()
        private var function = "-"

        init { code(0, inString = false) }

        private fun code(from: Int, inString: Boolean): Int {
            var i = from
            var braces = 0
            while (i < s.length) {
                when {
                    s.startsWith("//", i) -> i = s.indexOf('\n', i).takeIf { it >= 0 } ?: s.length
                    s.startsWith("/*", i) -> i = s.indexOf("*/", i) + 2
                    s.startsWith(QUOTES, i) -> i = string(i, QUOTES)
                    s[i] == '"' -> i = string(i, "\"")
                    s[i] == '\'' -> {
                        val end = s.indexOf('\'', i + if (s[i + 1] == '\\') 3 else 2)
                        note(i, s.substring(i + 1, end)); i = end + 1
                    }
                    else -> {
                        when (s[i]) {
                            '(' -> calls += s.substring(maxOf(0, i - 40), i + 1)
                            ')' -> calls.removeLastOrNull()
                            '{' -> braces++
                            '}' -> if (braces == 0 && inString) return i + 1 else braces--
                            'f' -> if (i == 0 || !s[i - 1].isLetterOrDigit()) FUN.matchAt(s, i)?.let { function = it.groupValues[1] }
                        }
                        i++
                    }
                }
            }
            return i
        }

        private fun string(from: Int, quote: String): Int {
            var i = from + quote.length
            val text = StringBuilder()
            while (!s.startsWith(quote, i)) {
                when {
                    quote.length == 1 && s[i] == '\\' -> i += 2
                    s.startsWith("\${", i) -> i = code(i + 2, inString = true)
                    else -> text.append(s[i++])
                }
            }
            note(from, text.toString())
            return i + quote.length
        }

        private fun note(at: Int, text: String) {
            if (text.any { it in 'Ѐ'..'ӿ' }) found += Found(function, calls.toList(), s.substring(0, at).count { it == '\n' } + 1, text)
        }
    }

    private companion object {
        const val QUOTES = "\"\"\""
        val FUN = Regex("""fun (?:<[^>]*> )?(?:[\w.<>]+\.)?(\w+)\(""")
    }
}
