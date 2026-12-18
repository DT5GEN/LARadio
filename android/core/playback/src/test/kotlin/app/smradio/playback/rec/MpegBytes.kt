package app.smradio.playback.rec

/** Made-up MP3 bytes for the tests: real frame headers, empty audio. */
internal object MpegBytes {
    /** One MPEG-1 layer III frame, 128 kbps, 48 kHz: 384 bytes, 24 ms. */
    fun frame128(): ByteArray = ByteArray(384).also {
        it[0] = 0xFF.toByte(); it[1] = 0xFB.toByte(); it[2] = 0x94.toByte()
    }

    /** One MPEG-2 layer III frame, 64 kbps, 24 kHz: 192 bytes, 24 ms. */
    fun frame64Low(): ByteArray = ByteArray(192).also {
        it[0] = 0xFF.toByte(); it[1] = 0xF3.toByte(); it[2] = 0x84.toByte()
    }

    fun frames(count: Int, frame: ByteArray): ByteArray = ByteArray(count * frame.size) { frame[it % frame.size] }
}
