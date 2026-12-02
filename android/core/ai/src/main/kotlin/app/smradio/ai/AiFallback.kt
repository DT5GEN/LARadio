package app.smradio.ai

/**
 * Services tried one after another, like the proxy profiles: the one that answered last goes first, the ones that
 * failed in the last [COOL_MS] go last (so a dead key does not slow every request). The first answer wins; when
 * all fail, the error lists every service and why.
 */
class AiFallback(private val now: () -> Long = System::currentTimeMillis) {
    private var lastGood: String? = null
    private val failedAt = HashMap<String, Long>()

    fun order(profiles: List<AiProfile>): List<AiProfile> {
        val t = now()
        return profiles.sortedWith(
            compareBy<AiProfile> { p -> failedAt[p.id]?.let { t - it < COOL_MS } == true }
                .thenBy { if (it.id == lastGood) 0 else 1 },
        )
    }

    /** The answer of the first service that gives one, with the service that gave it. */
    suspend fun <T> first(profiles: List<AiProfile>, ask: suspend (AiProfile) -> T): Pair<AiProfile, T> {
        if (profiles.isEmpty()) throw AllFailed(emptyList())
        val errors = ArrayList<Pair<AiProfile, Throwable>>()
        for (p in order(profiles)) {
            try {
                val v = ask(p)
                lastGood = p.id
                failedAt.remove(p.id)
                return p to v
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failedAt[p.id] = now()
                errors += p to e
            }
        }
        throw AllFailed(errors)
    }

    /** No service answered; [errors] in the order they were tried (empty: none connected). */
    class AllFailed(val errors: List<Pair<AiProfile, Throwable>>) :
        Exception(if (errors.isEmpty()) "no AI services" else errors.joinToString("; ") { "${it.first.name}: ${it.second.message}" })

    companion object {
        const val COOL_MS = 10 * 60_000L
    }
}
