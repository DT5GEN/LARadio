package app.smradio.skins

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** The photos of one place: a search of Wikimedia Commons by category, in random order, so every week brings others. */
object CommonsSearch {
    const val MIN_WIDTH = 1600
    /** kept of each place */
    const val PER_PLACE = 8
    /** asked for: about half pass the filter */
    private const val ASKED = 40

    fun requestUrl(place: PhotoPlace, widthPx: Int): String = CommonsPhotos.apiUrl(
        "generator" to "search", "gsrnamespace" to "6", "gsrlimit" to ASKED.toString(), "gsrsort" to "random",
        "gsrsearch" to "${where(place)} filemime:image/jpeg filew:>${MIN_WIDTH - 1}",
        "prop" to "imageinfo", "iiprop" to "url|size|extmetadata", "iiurlwidth" to widthPx.toString(),
        "iiextmetadatafilter" to "Artist|LicenseShortName|Categories|DateTimeOriginal",
    )

    /**
     * A category of a famous place holds car parks and beetles in boxes too, so quality images are asked for where there are
     * enough of them (D-227), with the categories inside: there are few in one category.
     */
    private fun where(place: PhotoPlace): String =
        if (!place.quality) "incategory:\"${place.categories.joinToString("|")}\""
        else "deepcat:\"${place.categories.first()}\" incategory:\"Quality images\""

    /** The photos fit for the header, at most [limit]; null when [json] is not an answer (an error, a sign-in page). */
    fun parse(json: String, place: PhotoPlace, limit: Int = PER_PLACE): List<HeaderPhoto>? =
        CommonsPhotos.pages(json)?.mapNotNull { photo(it, place) }?.take(limit)

    private fun photo(page: JsonObject, place: PhotoPlace): HeaderPhoto? {
        val info = CommonsPhotos.info(page) ?: return null
        val title = CommonsPhotos.title(page) ?: return null
        val words = title + "|" + CommonsPhotos.meta(info, "Categories")
        val fits = PhotoFilter.shape(info.number("width"), info.number("height")) &&
            PhotoFilter.recent(CommonsPhotos.meta(info, "DateTimeOriginal")) && PhotoFilter.subject(words)
        return if (fits) CommonsPhotos.photo(info, title, place.caption, PhotoFilter.evening(words)) else null
    }

    private fun JsonObject.number(name: String): Int = (this[name] as? JsonPrimitive)?.intOrNull ?: 0
}

/** What a photo of a place must be, judged by its size, date, title and categories: nobody looks at it beforehand. */
object PhotoFilter {
    /** lying, but not a narrow panorama: a polaroid shows a square of it */
    fun shape(width: Int, height: Int): Boolean =
        width >= CommonsSearch.MIN_WIDTH && height > 0 && width.toFloat() / height in 1.2f..2.4f

    private val year = Regex("\\b(1[89]|20)\\d\\d\\b")

    /** No archive pictures; a photo without a date stays. */
    fun recent(date: String): Boolean = year.find(date)?.let { it.value.toInt() >= 1995 } ?: true

    private val unwanted = words(
        // people and events
        "people|persons?|portraits?|m[ae]n|wom[ae]n|girls?|boys?|child(ren)?|kids|famil(y|ies)|actors?|actress(es)?|models?|nud\\w*|" +
            "topless|bikinis?|politicians?|mayors?|celebrit\\w*|heroes|protest\\w*|demonstrations?|rall(y|ies)|parades?|marathons?|" +
            "festivals?|concerts?|weddings?|surfers?|volleyball|sports?|skat\\w*|players?|cosplay\\w*|tourists?|lifeguards?|veterans?|war",
        // trademarks, signs, papers, art
        "hollywood sign|signs?|signage|logos?|billboards?|advertis\\w*|neon|disney\\w*|mcdonald\\w*|starbucks|coca|rayban|sunglasses|" +
            "maps?|diagrams?|drawings?|paintings?|postcards?|engravings?|lithographs?|stereo\\w*|documents?|books?|newspapers?|" +
            "plaques?|memorials?|(?<!wiki loves )(?<!heritage )monuments?(?! valley)|graffiti|murals?|statues?|sculptures?|watermarks?|m\\*a\\*s\\*h|mash|tv series",
        // archives and services
        "historical|latimes|uclamss|black and white|monochrome|nrcs|air force|army|navy|military|marines|coast guard|milimedia|space shuttle",
        // misfortune and rubbish
        "police|homeless\\w*|crimes?|fires?|wildfires?|burn\\w*|damage\\w*|accidents?|crash\\w*|wrecks?|demoli\\w*|ruins|trash|litter|" +
            "pollution|toilets?|weapons?|guns?|construction|abandoned",
        // close-ups and insides
        "interiors?|inside|altars?|altarpieces?|(pipe )?organs?(?! pipes)|(bas-)?reliefs?|ducks?|sheep|" +
            "frogs?|amphibians?|bees?|wasps?|flags?|football\\w*|soccer|satellites?|beers?|bunkers?|artillery|cannons?|submarines?|" +
            "rooms?|equipment|telescopes?|fresnel|visitor cent(er|re)s?|schools?|restaurants?|food|parking|" +
            "entrances?|trains?|locomotives?|buses|metro|helicopters?|automobiles?|cars?|trucks?|jeeps?|bicycles?|cruiser|" +
            "insects?|birds?|pelicans?|(sea)?gulls?|larus|\\w+idae|animals?|mammals?|reptiles?|lizards?|snakes?|fish|spiders?|dogs?|cats?|cougars?|puma|" +
            "fungi|herbarium|seaweed|geocaching|sand castles?",
    )

    /** [words]: the title and the categories, divided by «|». */
    fun subject(words: String): Boolean = !unwanted.containsMatchIn(words.replace('_', ' '))

    private val evening = words("night|sunsets?|dusk|evening|twilight|blue hour|moon\\w*")

    fun evening(words: String): Boolean = evening.containsMatchIn(words.replace('_', ' '))

    private fun words(vararg groups: String) = Regex("(?<!\\w)(${groups.joinToString("|")})(?!\\w)", RegexOption.IGNORE_CASE)
}
