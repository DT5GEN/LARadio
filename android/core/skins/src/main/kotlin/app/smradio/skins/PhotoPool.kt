package app.smradio.skins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** The photos of one place and when they were asked for. */
data class PlacePhotos(val key: String, val askedAtMs: Long, val photos: List<HeaderPhoto>)

/** The photos of all places, kept in a file between launches; each place is asked again after a week. */
data class PhotoPool(val places: List<PlacePhotos> = emptyList()) {
    /** every photo once, though a file may belong to two places */
    val photos: List<HeaderPhoto> get() = places.flatMap { it.photos }.distinctBy { it.title.replace('_', ' ').lowercase() }

    /** Which of [keys] to ask now: never asked ones first, then the oldest, no more than [count]. */
    fun due(keys: List<String>, now: Long, count: Int): List<String> {
        val asked = places.associate { it.key to it.askedAtMs }
        return keys.filter { key -> asked[key].let { it == null || now - it !in 0 until MAX_AGE_MS } }
            .sortedBy { asked[it] ?: Long.MIN_VALUE }
            .take(count)
    }

    /** [fresh] photos of the place [key] instead of the old ones; those [liked] stay, and all do when nothing came. */
    fun with(key: String, now: Long, fresh: List<HeaderPhoto>, liked: Set<String> = emptySet()): PhotoPool {
        val old = places.firstOrNull { it.key == key }?.photos.orEmpty()
        val kept = if (fresh.isEmpty()) old else old.filter { it.title in liked }
        return PhotoPool(places.filter { it.key != key } + PlacePhotos(key, now, (kept + fresh).distinctBy { it.title }))
    }

    /** Without the places that left the app's list. */
    fun only(keys: Collection<String>): PhotoPool = PhotoPool(places.filter { it.key in keys })

    /** The places of one [country]. */
    fun of(country: String): PhotoPool = PhotoPool(places.filter { countryOf(it.key) == country })

    /**
     * Without the countries listened to long ago: besides Los Angeles and the country [now] only the [count] - 1 asked for
     * last. Of the others the [liked] photos stay.
     */
    fun keepCountries(now: String, count: Int, liked: Set<String>): PhotoPool {
        val recent = places.filter { countryOf(it.key) != LOS_ANGELES && countryOf(it.key) != now }
            .groupBy { countryOf(it.key) }.entries.sortedByDescending { (_, list) -> list.maxOf { it.askedAtMs } }.take(count - 1).map { it.key }
        val kept = recent + LOS_ANGELES + now
        return PhotoPool(places.mapNotNull { place ->
            if (countryOf(place.key) in kept) place
            else place.photos.filter { it.title in liked }.takeIf { it.isNotEmpty() }?.let { place.copy(askedAtMs = 0, photos = it) }
        })
    }

    private fun countryOf(key: String): String = COUNTRY.find(key)?.groupValues?.get(1) ?: LOS_ANGELES

    /** The captions as [captionOf] gives them now by the place and the title: a list kept by an older version had its own. */
    fun named(captionOf: (String, String) -> String?): PhotoPool =
        PhotoPool(places.map { place -> place.copy(photos = place.photos.map { it.copy(caption = captionOf(place.key, it.title) ?: it.caption) }) })

    fun encode(): String = JsonArray(places.map { place ->
        JsonObject(mapOf(
            "key" to JsonPrimitive(place.key), "askedAt" to JsonPrimitive(place.askedAtMs),
            "photos" to JsonArray(place.photos.map { p ->
                JsonObject(mapOf(
                    "title" to JsonPrimitive(p.title), "caption" to JsonPrimitive(p.caption), "imageUrl" to JsonPrimitive(p.imageUrl),
                    "pageUrl" to JsonPrimitive(p.pageUrl), "author" to JsonPrimitive(p.author), "license" to JsonPrimitive(p.license),
                    "evening" to JsonPrimitive(p.evening),
                ))
            }),
        ))
    }).toString()

    companion object {
        private val COUNTRY = Regex("^([a-z]{2})/")

        const val MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L

        fun decode(text: String): PhotoPool = try {
            PhotoPool(Json.parseToJsonElement(text).jsonArray.map { e ->
                val place = e.jsonObject
                PlacePhotos(
                    place.getValue("key").jsonPrimitive.content, place.getValue("askedAt").jsonPrimitive.long,
                    place.getValue("photos").jsonArray.map { photo(it.jsonObject) },
                )
            })
        } catch (_: Exception) {
            PhotoPool()
        }

        private fun photo(o: JsonObject): HeaderPhoto {
            fun s(name: String) = o.getValue(name).jsonPrimitive.content
            return HeaderPhoto(
                s("title"), s("caption"), s("imageUrl"), s("pageUrl"), s("author"), s("license"),
                o.getValue("evening").jsonPrimitive.boolean,
            )
        }
    }
}
