package app.smradio.text

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import app.smradio.R
import app.smradio.data.COUNTRIES
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.playback.StationSearch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** A text of the resources that is a list of names: "US=США (вся страна)|GB=Великобритания". */
internal fun namesIn(text: String): Map<String, String> = text.split('|').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }

/** How countries are called: the names of ours first, the rest as the phone calls them in that language. */
object CountryNames {
    private val ours = ConcurrentHashMap<String, Map<String, String>>()

    /** [id]: "de", "la" for Los Angeles; [get] gives the texts of the language. */
    fun of(id: String, get: (Int) -> String): String {
        if (id == "la") return get(R.string.los_angeles)
        val tag = get(R.string.language_code)
        val code = id.uppercase()
        ours.getOrPut(tag) { namesIn(get(R.string.country_names)) }[code]?.let { return it }
        val english = COUNTRIES.find { it.code == code }?.name ?: code
        return if (tag == "en") english else Locale("", code).getDisplayCountry(Locale.forLanguageTag(tag)).takeIf { it.isNotBlank() && it != code } ?: english
    }
}

fun Context.countryName(id: String): String = CountryNames.of(id) { getString(it) }

@Composable
internal fun countryName(id: String): String { val texts = LocalResources.current; return CountryNames.of(id) { texts.getString(it) } }

@Composable
internal fun regionName(r: Region): String = countryName(r.id)

private val GENRES = mapOf(
    "hiphop" to R.string.genre_hiphop, "classic-hiphop" to R.string.genre_classic_hiphop, "rnb" to R.string.genre_rnb,
    "top40" to R.string.genre_top40, "latin" to R.string.genre_latin, "alternative" to R.string.genre_alternative,
    "rock" to R.string.genre_rock, "classic-hits" to R.string.genre_classic_hits, "jazz" to R.string.genre_jazz,
    "classical" to R.string.genre_classical, "eclectic" to R.string.genre_eclectic, "country" to R.string.genre_country,
    "electronic" to R.string.genre_electronic, "adult" to R.string.genre_adult, "news" to R.string.genre_news,
    "folk" to R.string.genre_folk, "schlager" to R.string.genre_schlager,
)

/** A genre the catalog has and the app does not know yet is called as the catalog calls it. */
fun Context.genreName(g: Genre): String = GENRES[g.id]?.let { getString(it) } ?: if (Language.of(this) == Language.RU) g.nameRu.ifEmpty { g.name } else g.name

@Composable
internal fun genreName(g: Genre): String = GENRES[g.id]?.let { stringResource(it) } ?: if (language() == Language.RU) g.nameRu.ifEmpty { g.name } else g.name

/** The words of a request by voice in all the languages of the app, whichever it speaks now. */
object SearchWords {
    private var known: StationSearch.Words? = null

    @Synchronized
    fun of(context: Context): StationSearch.Words = known ?: run {
        val all = Language.entries.map { context.speaking(it) }
        StationSearch.Words(
            all.flatMap { it.getString(R.string.voice_words).split('|') }.toSet(),
            GENRES.mapValues { (_, id) -> all.map { it.getString(id) } },
        )
    }.also { known = it }
}

/** A photo or a video of Los Angeles: the lists have English names, Russian has its own. */
@Composable
internal fun photoCaption(english: String): String {
    val names = stringResource(R.string.photo_captions)
    if (names.isEmpty()) return english
    // the list of the authors marks a video
    val video = english.startsWith("▶ ")
    val name = captions.getOrPut(names) { namesIn(names) }[english.removePrefix("▶ ")] ?: return english
    return if (video) "▶ $name" else name
}

private val captions = ConcurrentHashMap<String, Map<String, String>>()
