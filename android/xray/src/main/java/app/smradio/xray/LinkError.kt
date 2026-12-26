package app.smradio.xray

/**
 * A link that cannot be used, or a core that does not run. The app has the words for the screen by [why] and [about];
 * [log] goes to the journal.
 */
class LinkError(val why: Why, val log: String, val about: String = "") : IllegalArgumentException(log) {
    enum class Why {
        PROTOCOL, BAD_ADDRESS, NO_HOST, PORT, TRANSPORT, SECURITY, REALITY_KEY, UUID, PASSWORD, VMESS, PLUGIN, LOGIN, BASE64, METHOD,
        CORE_MISSING, CORE_CONFIG,
        /** the core has said it itself, in [about] */
        CORE_SAID,
    }
}
