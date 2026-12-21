package app.smradio.skins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.util.Random

/** The photos shown since [atMs]: their [titles], and [seen] — all shown in this round, not to come again before its end. */
data class PhotoTurn(val number: Int, val atMs: Long, val titles: List<String>, val seen: Set<String>) {
    /** Also over when the clock was set back. */
    fun isOver(now: Long, periodMs: Long): Boolean = now - atMs !in 0 until periodMs

    fun encode(): String = JsonObject(mapOf(
        "number" to JsonPrimitive(number), "at" to JsonPrimitive(atMs),
        "titles" to JsonArray(titles.map(::JsonPrimitive)), "seen" to JsonArray(seen.map(::JsonPrimitive)),
    )).toString()

    companion object {
        fun decode(text: String?): PhotoTurn? = try {
            text?.let { Json.parseToJsonElement(it).jsonObject }?.let { o ->
                PhotoTurn(
                    o.getValue("number").jsonPrimitive.int, o.getValue("at").jsonPrimitive.long,
                    strings(o.getValue("titles")), strings(o.getValue("seen")).toSet(),
                )
            }
        } catch (_: Exception) {
            null
        }

        private fun strings(list: JsonElement) = list.jsonArray.map { it.jsonPrimitive.content }
    }
}

/** Chooses the next photos at random: none twice before all were shown, except liked ones, which come back sooner. */
object PhotoTurns {
    fun isEvening(hour: Int): Boolean = hour >= 18 || hour < 6

    /**
     * The turn after [last]. Every second turn has one of the [liked] photos. In the [evening] all but one photo are of
     * the evening, in the daytime none, as long as there are such; photos of different places are preferred.
     */
    fun next(
        pool: List<HeaderPhoto>, count: Int, last: PhotoTurn?, nowMs: Long, evening: Boolean, liked: Set<String>, random: Random,
    ): PhotoTurn {
        val number = (last?.number ?: 0) + 1
        val before = last?.titles.orEmpty().toSet()
        val picked = mutableListOf<HeaderPhoto>()

        fun fill(from: List<HeaderPhoto>) = add(picked, from, count, evening, random)

        if (number % 2 == 0 && pool.size > count) {
            val favourites = pool.filter { it.title in liked }
            val choice = favourites.filter { it.title !in before }.ifEmpty { favourites }
            if (choice.isNotEmpty()) picked += choice[random.nextInt(choice.size)]
        }
        var seen = last?.seen.orEmpty()
        fill(pool.filter { it.title !in seen })
        seen = seen + picked.map { it.title }
        if (picked.size < count) {
            // the round is over: the rest comes from the next one, if possible not what was shown just now
            val tail = picked.toSet()
            fill(pool.filter { it.title !in before })
            fill(pool)
            seen = (picked - tail).map { it.title }.toSet()
        }
        return PhotoTurn(number, nowMs, picked.map { it.title }, seen)
    }

    /**
     * [loaded] with others out of [stock] (the photos on the phone) up to [count]: when the network gives only some of
     * the new photos, one of them must not take every place.
     */
    fun fill(loaded: List<HeaderPhoto>, stock: List<HeaderPhoto>, count: Int, evening: Boolean, random: Random): List<HeaderPhoto> =
        loaded.toMutableList().also { add(it, stock, count, evening, random) }

    /** Adds photos of [from] to [picked] up to [count], none twice: the right time of the day first, then other places. */
    private fun add(picked: MutableList<HeaderPhoto>, from: List<HeaderPhoto>, count: Int, evening: Boolean, random: Random) {
        val left = from.filterNot { p -> picked.any { it.title == p.title } }.toMutableList()
        while (picked.size < count && left.isNotEmpty()) {
            val wantEvening = evening && picked.count { it.evening } < count - 1
            val scores = left.map { p ->
                (if (p.evening == wantEvening) 2 else 0) + (if (picked.none { it.caption == p.caption }) 1 else 0)
            }
            val best = scores.max()
            val choice = left.filterIndexed { i, _ -> scores[i] == best }.let { it[random.nextInt(it.size)] }
            picked += choice
            left -= choice
        }
    }
}
