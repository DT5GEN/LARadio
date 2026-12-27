package app.smradio.skins

import java.io.File
import java.io.IOException

/**
 * Photo copies in [dir], no more than [maxBytes] together: the ones not used for longest are deleted first. The folder
 * is made anew for every write, because the system may delete a cache with its folders while the app lives.
 */
class PhotoFolder(
    private val dir: File,
    private val maxBytes: Long = Long.MAX_VALUE,
    /** the names of the copies that are never deleted to make room */
    private val kept: () -> Set<String> = { emptySet() },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** The copy called [name], or null when it has to be downloaded. */
    fun get(name: String): File? = peek(name)?.also { it.setLastModified(clock()) }

    /** Like [get], but only a look: the copy does not count as used. */
    fun peek(name: String): File? = File(dir, name).takeIf { it.isFile && it.length() > 0L }

    @Throws(IOException::class)
    fun put(name: String, bytes: ByteArray): File {
        dir.mkdirs()
        val file = File(dir, name)
        val tmp = File.createTempFile(name, ".tmp", dir)
        try {
            tmp.writeBytes(bytes)
            // some file systems refuse to rename over an existing file
            if (!tmp.renameTo(file)) file.writeBytes(bytes)
        } finally {
            tmp.delete()
        }
        file.setLastModified(clock())
        trim(keep = file)
        return file
    }

    private fun trim(keep: File) {
        val files = dir.listFiles().orEmpty().filter { it.isFile }
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        val always = kept()
        for (file in files.filter { it != keep && it.name !in always }.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) return
            val size = file.length()
            if (file.delete()) total -= size
        }
    }
}
