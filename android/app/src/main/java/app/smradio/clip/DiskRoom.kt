package app.smradio.clip

import android.system.ErrnoException
import android.system.Os
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.nio.channels.FileChannel

/**
 * A short sound is kept in the memory, a long one in a file that is read and written like memory (D-250). The file has no
 * name any more from the beginning: its room is free as soon as nobody needs the sound, also after a crash.
 */
internal class DiskRoom(private val files: ClipFiles) : SoundRoom {
    override fun take(count: Int): ShortBuffer {
        if (count <= SHORT) return ShortBuffer.allocate(count)
        val bytes = count * 2L
        // the long sounds before this one are let go only when the memory is tidied up
        Runtime.getRuntime().gc()
        if (!files.room(bytes)) throw ClipException(ClipProblem.SPACE)
        val file = files.work()
        try {
            RandomAccessFile(file, "rw").use {
                // the room is taken now: a phone that is full in the middle of writing would end the app
                Os.posix_fallocate(it.fd, 0, bytes)
                return it.channel.map(FileChannel.MapMode.READ_WRITE, 0, bytes).order(ByteOrder.nativeOrder()).asShortBuffer()
            }
        } catch (e: ErrnoException) {
            throw ClipException(ClipProblem.SPACE, e)
        } finally {
            file.delete()
        }
    }

    private companion object {
        /** a minute of a song */
        const val SHORT = 6_000_000
    }
}
