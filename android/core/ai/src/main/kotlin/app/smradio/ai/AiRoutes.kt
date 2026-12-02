package app.smradio.ai

/**
 * The ways a request to an AI service may go and the models it tries. A service may refuse a whole country
 * ("Access denied by security policy", HTTP 403/451): then the same request goes through the user's VPN profiles,
 * like a blocked station. A free model is often overloaded (429) or retired (404): then the next model of the list
 * or the spare model of the kind is asked. A wrong key (401) or no money (402) ends at once: no way or model helps.
 */
object AiRoutes {
    const val AUTO = "auto"
    const val VPN = "vpn"
    const val DIRECT_ONLY = "direct"

    /** a way out: the network as it is */
    const val DIRECT = -1

    /** Ways in the order they are tried: [DIRECT] or the index of a VPN profile. */
    fun plan(route: String, vpnCount: Int): List<Int> = when (route) {
        VPN -> (0 until vpnCount).toList()
        DIRECT_ONLY -> listOf(DIRECT)
        else -> listOf(DIRECT) + (0 until vpnCount)
    }

    /** The models to try: the profile's list (comma-separated), then the spare ones of its kind. */
    fun models(p: AiProfile, deep: Boolean): List<String> {
        val own = (if (deep) p.deep else p.model).split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return (own + AiKinds.of(p.kind).spare).distinct()
    }

    /** a way that failed by the network is tried last for this long */
    const val COOL_MS = 10 * 60_000L

    /** The way that answered last first, then the others in their order, the ones that failed lately last. */
    fun order(ways: List<Int>, lastGood: Int?, failedAt: Map<Int, Long>, now: Long): List<Int> {
        fun bad(w: Int) = failedAt[w]?.let { now - it < COOL_MS } == true
        return ways.sortedWith(compareBy<Int> { if (it == lastGood) 0 else if (bad(it)) 2 else 1 })
    }

    fun nextModel(code: Int) = code == 429 || code == 404 || code in 500..599
    fun nextRoute(code: Int) = code == 403 || code == 451

    fun cycle(route: String) = when (route) {
        AUTO -> VPN
        VPN -> DIRECT_ONLY
        else -> AUTO
    }
}
