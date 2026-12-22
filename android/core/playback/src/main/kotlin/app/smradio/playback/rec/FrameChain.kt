package app.smradio.playback.rec

import java.io.InputStream

/**
 * Does a saved file hold every frame it should? An MP3 frame keeps part of its sound in the frames before it (the "bit
 * reservoir"), so bytes lost while recording leave all headers in place, and a decoder silently drops the frame.
 * Only headers are read, nothing is decoded: a song takes as long as reading its file.
 */
object FrameChain {
    /** [lost]: frames whose sound is not all there; [firstMs]: where the first of them is; [junk]: bytes between frames. */
    data class Report(val frames: Int, val ms: Long, val lost: Int, val firstMs: Long?, val junk: Long) {
        val whole get() = lost == 0
    }

    /** Reads [input] to the end; closing it is up to the caller. */
    fun check(ext: String, input: InputStream): Report = when (ext) {
        "mp3", "aac" -> Walk(ext, input).run()
        else -> Report(0, 0, 0, null, 0)
    }

    private class Walk(private val ext: String, private val input: InputStream) {
        private val b = ByteArray(64 * 1024)
        private var at = 0
        private var end = 0

        private var frames = 0
        private var seconds = 0.0
        private var lost = 0
        private var firstMs: Long? = null
        private var junk = 0L

        /** the reservoir: bytes of sound seen so far, where the last frame's sound ended, before what nothing is known */
        private var pos = 0L
        private var used = 0L
        private var known = 0L
        /** a song cut out of the air begins with frames whose sound was before the cut */
        private var head = true

        fun run(): Report {
            skipTag()
            var gap = 0
            while (need(HEADER)) {
                val f = frame(at)
                // after a gap a header must be followed by another one: sound may look like a header
                if (f == null || (gap > 0 || frames == 0) && need(f.bytes + HEADER) && frame(at + f.bytes) == null) {
                    at++
                    gap++
                    continue
                }
                if (!need(f.bytes)) break // the last frame is cut: the song was stopped there
                val short = shortTo(f.bytes)
                if (short > 0) {
                    // bytes are missing inside this frame: the next one begins before its end
                    lose()
                    head = false
                    known = pos
                    count(f)
                    at += short
                    continue
                }
                if (gap > 0 && frames > 0) { junk += gap; known = pos; head = false }
                val whole = if (ext == "mp3") reservoir(f.bytes) else gap == 0 || frames == 0
                if (!whole) lose()
                gap = 0
                count(f)
                at += f.bytes
            }
            return Report(frames, ms(), lost, firstMs, junk)
        }

        private fun lose() { lost++; if (firstMs == null) firstMs = ms() }

        private fun count(f: FrameSync.MpegFrame) { frames++; seconds += f.samples.toDouble() / f.sampleRate }

        /** Where inside the frame of [bytes] at [at] the next one already begins; 0 when the frame is all there. */
        private fun shortTo(bytes: Int): Int {
            if (!need(bytes + HEADER) || frame(at + bytes) != null) return 0
            for (i in HEADER until bytes) {
                if (!need(i + HEADER)) return 0
                val f = frame(at + i) ?: continue
                if (need(i + f.bytes + HEADER) && frame(at + i + f.bytes) != null) return i
            }
            return 0
        }

        private fun ms() = Math.round(seconds * 1000)

        /** The frame at [at] finds its sound in the bytes before it. */
        private fun reservoir(bytes: Int): Boolean {
            val v1 = b[at + 1].toInt() and 0x08 != 0
            val crc = if (b[at + 1].toInt() and 1 == 0) 2 else 0
            val channels = if ((b[at + 3].toInt() and 0xC0) == 0xC0) 1 else 2
            val side = at + HEADER_BYTES + crc
            val sideBytes = if (v1) (if (channels == 1) 17 else 32) else (if (channels == 1) 9 else 17)
            val back = if (v1) bits(side, 0, 9) else bits(side, 0, 8)
            var bit = if (v1) 9 + (if (channels == 1) 5 else 3) + 4 * channels else 8 + channels
            var size = 0
            repeat((if (v1) 2 else 1) * channels) {
                size += bits(side, bit, 12)
                bit += if (v1) 59 else 63
            }
            val start = pos - back
            val stop = start + (size + 7) / 8
            pos += bytes - HEADER_BYTES - crc - sideBytes
            val whole = start >= known && start >= used && stop <= pos
            used = stop
            if (head && start < known) return true
            head = false
            return whole
        }

        private fun bits(from: Int, bit: Int, count: Int): Int {
            var v = 0
            for (i in bit until bit + count) v = (v shl 1) or ((b[from + (i shr 3)].toInt() shr (7 - (i and 7))) and 1)
            return v
        }

        private fun frame(i: Int): FrameSync.MpegFrame? =
            if (ext == "mp3") FrameSync.mpegFrame(b, i)?.takeIf { it.bytes > MIN_FRAME } else FrameSync.adtsFrame(b, i)

        private fun skipTag() {
            if (!need(10) || b[at] != 'I'.code.toByte() || b[at + 1] != 'D'.code.toByte() || b[at + 2] != '3'.code.toByte()) return
            var left = 10 + ((b[at + 6].toInt() and 0x7F) shl 21 or ((b[at + 7].toInt() and 0x7F) shl 14) or
                ((b[at + 8].toInt() and 0x7F) shl 7) or (b[at + 9].toInt() and 0x7F))
            while (left > 0 && need(1)) {
                val k = minOf(left, end - at)
                at += k
                left -= k
            }
        }

        /** [n] bytes from [at] are in the buffer; false at the end of the file. */
        private fun need(n: Int): Boolean {
            if (end - at >= n) return true
            System.arraycopy(b, at, b, 0, end - at)
            end -= at
            at = 0
            while (end < n) {
                val k = input.read(b, end, b.size - end)
                if (k < 0) return false
                end += k
            }
            return true
        }
    }

    private const val HEADER_BYTES = FrameSync.MPEG_HEADER
    /** enough for the header of either kind */
    private const val HEADER = 7
    /** a header, a checksum and the longest side block */
    private const val MIN_FRAME = 4 + 2 + 32
}
