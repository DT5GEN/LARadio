package app.smradio.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** A release is two files (D-201). */
enum class FileKind(internal val key: String) {
    USUAL("usual"), OLD_PHONES("oldPhones");

    companion object {
        /** The kind that is installed, by what is inside of it: only the one for old phones has code for their processors. */
        fun of(entries: Iterable<String>): FileKind = if (entries.any { it.startsWith("lib/armeabi-v7a/") }) OLD_PHONES else USUAL
    }
}

data class UpdateFile(val url: String, val size: Long, val sha256: String)

/** The last release, from update.json beside the catalog. [source]: its text, to be kept. */
data class UpdateInfo(val version: String, val versionCode: Long, private val files: Map<FileKind, UpdateFile>, private val news: Map<String, List<String>>, val source: String) {
    fun file(kind: FileKind): UpdateFile = files.getValue(kind)

    /** the lines of "what is new" in [language], a code like "ru" */
    fun news(language: String): List<String> = news[language] ?: news["en"].orEmpty()

    /**
     * Newer than the installed [version], "0.11.0-998" too: a build of the branch and the release of the same version are the
     * same to the listener. The phone installs only a higher [versionCode].
     */
    fun newerThan(version: String, versionCode: Long): Boolean = this.versionCode > versionCode && numbers(version).let { mine ->
        val its = numbers(this.version)
        mine.isEmpty() || (0 until maxOf(its.size, mine.size)).map { (its.getOrElse(it) { 0 }).compareTo(mine.getOrElse(it) { 0 }) }.firstOrNull { it != 0 }?.let { it > 0 } ?: false
    }

    companion object {
        const val NEWS_MOST = 5
        const val LINE_MOST = 200
        /** no file of ours is bigger; a number beyond it is a mistake */
        private const val SIZE_MOST = 500_000_000L

        // nothing else is ever downloaded; no "..", no parameters, nothing encoded
        private val ours = Regex("https://github\\.com/DT5GEN/LARadio/releases/download/v[0-9][0-9.]*/[A-Za-z0-9][A-Za-z0-9.-]*\\.apk")
        private val versions = Regex("[0-9]+(\\.[0-9]+){1,3}")
        private val sums = Regex("[0-9a-f]{64}")

        private fun numbers(version: String): List<Int> = version.substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }

        /** null: not a description of a release, or one with something strange in it. */
        fun parse(text: String): UpdateInfo? {
            val o = try { Json.parseToJsonElement(text) as? JsonObject } catch (_: Exception) { null } ?: return null
            val version = o.text("version")?.takeIf(versions::matches) ?: return null
            val code = o.number("versionCode")?.takeIf { it > 0 } ?: return null
            val files = FileKind.entries.associateWith { file((o["files"] as? JsonObject)?.get(it.key) as? JsonObject) ?: return null }
            val news = (o["news"] as? JsonObject).orEmpty().mapValues { (_, lines) ->
                (lines as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.take(LINE_MOST)?.ifEmpty { null } }.take(NEWS_MOST)
            }.filterValues { it.isNotEmpty() }
            return UpdateInfo(version, code, files, news, text)
        }

        private fun file(o: JsonObject?): UpdateFile? {
            val url = o?.text("url")?.takeIf(ours::matches) ?: return null
            val size = o.number("size")?.takeIf { it in 1..SIZE_MOST } ?: return null
            val sum = o.text("sha256")?.takeIf(sums::matches) ?: return null
            return UpdateFile(url, size, sum)
        }

        private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.content
        private fun JsonObject.number(name: String) = (this[name] as? JsonPrimitive)?.longOrNull
    }
}
