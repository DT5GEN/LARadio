package app.smradio.playback

/**
 * Keeps the "network parameters" log to real changes (type, VPN, validation, metering). The system calls back every
 * few seconds as its speed guess jumps (2 / 42 / 52 / 69 Mbit/s on the same Wi-Fi, log 02.12 19:27–20:51, and 50
 * calls in one millisecond at 20:28:59); each call meant a system query and a log line written to the file — work in
 * the background for nothing.
 */
class NetLogFilter {
    private var last: String? = null

    fun shouldLog(description: String): Boolean {
        val key = description.substringBefore(", ↓")
        if (key == last) return false
        last = key
        return true
    }
}
