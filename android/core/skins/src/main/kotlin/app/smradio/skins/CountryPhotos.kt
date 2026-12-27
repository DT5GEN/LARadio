package app.smradio.skins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Los Angeles: its places are in [LaPlaces], and its photos are shown until the listener has listened to a country. */
const val LOS_ANGELES = "la"

/**
 * Places of the other countries (D-227), kept as data in the app: {"de": [{"name": "Neuschwanstein", "categories":
 * ["Neuschwanstein Castle"]}]}. Each was checked by looking at the photos it gives. A country that is not here keeps the
 * photos shown before.
 */
class CountryPhotos(private val places: Map<String, List<PhotoPlace>>) {
    /** the codes of the countries with places, Los Angeles among them */
    val countries: Set<String> = places.filterValues { it.isNotEmpty() }.keys + LOS_ANGELES

    fun of(country: String): List<PhotoPlace> = if (country == LOS_ANGELES) LaPlaces.all else places[country].orEmpty()

    fun has(country: String): Boolean = country in countries

    companion object {
        /** Unreadable data leaves Los Angeles alone. */
        fun decode(text: String): CountryPhotos = CountryPhotos(try {
            Json.parseToJsonElement(text).jsonObject.mapValues { (country, list) ->
                list.jsonArray.map { e ->
                    val o = e.jsonObject
                    PhotoPlace(
                        o.getValue("name").jsonPrimitive.content, o.getValue("categories").jsonArray.map { it.jsonPrimitive.content }, country,
                    )
                }
            }
        } catch (_: Exception) {
            emptyMap()
        })
    }
}
