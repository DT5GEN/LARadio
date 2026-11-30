package app.smradio.xray

/** Where the core module writes its log lines; the app forwards them to its own event log. */
interface XrayLog {
    fun i(tag: String, msg: String)
    fun w(tag: String, msg: String)
    fun e(tag: String, msg: String, t: Throwable? = null)
}
