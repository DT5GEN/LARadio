package app.smradio.copy

import app.smradio.alarm.Alarm
import app.smradio.alarm.AlarmTime
import app.smradio.data.Station
import app.smradio.playback.dsp.EQ_BANDS
import app.smradio.schedule.RecPlan
import app.smradio.schedule.Repeat
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.TimeZone

/** Where the app keeps a value of the copy. */
enum class CopyStore { SETTINGS, DISPLAY, AUDIO, WEATHER, TRANSLATION, PLAYBACK, ICON, LANGUAGE }

/**
 * One value that goes into the copy. Only what is listed here is ever read for it or written from it: keys of services and
 * the ways of the network are not, so they cannot get out by mistake.
 */
sealed class CopyKey<T : Any>(val store: CopyStore, val name: String, private val fits: (T) -> Boolean) {
    val id: String get() = "${store.name.lowercase()}.$name"

    class Text(store: CopyStore, name: String, fits: (String) -> Boolean = { it.length <= SHORT }) : CopyKey<String>(store, name, fits)
    class Flag(store: CopyStore, name: String) : CopyKey<Boolean>(store, name, { true })
    class Whole(store: CopyStore, name: String, range: IntRange) : CopyKey<Int>(store, name, { it in range })
    class Part(store: CopyStore, name: String, range: ClosedFloatingPointRange<Float>) : CopyKey<Float>(store, name, { it in range })
    class Words(store: CopyStore, name: String) : CopyKey<Set<String>>(store, name, { set -> set.size <= MANY && set.all { it.length <= LONG } })

    internal fun write(value: Any): JsonElement? = when (this) {
        is Text -> (value as? String)?.let(::JsonPrimitive)
        is Flag -> (value as? Boolean)?.let(::JsonPrimitive)
        is Whole -> (value as? Int)?.let(::JsonPrimitive)
        is Part -> (value as? Float)?.let(::JsonPrimitive)
        is Words -> (value as? Set<*>)?.let { set -> JsonArray(set.map { JsonPrimitive(it.toString()) }) }
    }

    /** null: not of this kind, or out of its limits */
    internal fun read(json: JsonElement): Any? {
        val one = json as? JsonPrimitive
        val value: Any? = when (this) {
            is Text -> one?.takeIf { it.isString }?.content
            is Flag -> one?.takeIf { !it.isString }?.booleanOrNull
            is Whole -> one?.takeIf { !it.isString }?.intOrNull
            is Part -> one?.takeIf { !it.isString }?.floatOrNull
            is Words -> (json as? JsonArray)?.let { list -> list.map { e -> (e as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null }.toSet() }
        }
        @Suppress("UNCHECKED_CAST") // of the kind that has just been read
        return value?.takeIf { fits(it as T) }
    }

    private companion object {
        const val SHORT = 100
        const val LONG = 2_000
        const val MANY = 20_000
    }
}

/** What the listener has made of the app, in one file. */
data class SettingsCopy(
    /** the app that has written it */
    val version: String,
    val timeMs: Long,
    /** by [CopyKey.id]; what is missing was never chosen, so it goes back to what the app begins with */
    val values: Map<String, Any>,
    val stations: List<Station> = emptyList(),
    val alarms: List<Alarm> = emptyList(),
    val plans: List<RecPlan> = emptyList(),
    /** the starred texts of songs, as the library writes them */
    val texts: JsonArray = JsonArray(emptyList()),
) {
    val favorites: Int get() = (values[FAVORITES.id] as? Set<*>)?.size ?: 0
    val photos: Int get() = (values[LIKED_PHOTOS.id] as? Set<*>)?.size ?: 0

    operator fun get(key: CopyKey<*>): Any? = values[key.id]

    /** The alarms as they are to be set now: the days they were made for may be long over. */
    fun alarmsNow(now: Long, zone: TimeZone = TimeZone.getDefault()): List<Alarm> =
        alarms.map { if (it.enabled) AlarmTime.enable(it, now, zone) else AlarmTime.disable(it) }

    fun encode(): String = JSON.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("app", APP)
            put("what", WHAT)
            put("schema", SCHEMA)
            put("version", version)
            put("date", timeMs)
            put("values", buildJsonObject { for (k in KEYS) values[k.id]?.let(k::write)?.takeIf { k.read(it) != null }?.let { put(k.id, it) } })
            put("stations", JSON.encodeToJsonElement(ListSerializer(Station.serializer()), stations))
            put("alarms", JSON.encodeToJsonElement(ListSerializer(Alarm.serializer()), alarms))
            put("plans", JSON.encodeToJsonElement(ListSerializer(RecPlan.serializer()), plans))
            put("texts", texts)
        },
    )

    /** Why a file is not taken. */
    enum class Wrong { ALIEN, DAMAGED, NEWER, TOO_BIG }

    sealed interface Read {
        data class Good(val copy: SettingsCopy) : Read
        data class Bad(val why: Wrong) : Read
    }

    companion object {
        const val APP = "app.smradio"
        private const val WHAT = "settings"
        /** grows when an older app could not understand the file any more */
        const val SCHEMA = 1
        const val MOST_BYTES = 20_000_000

        private val JSON = Json { ignoreUnknownKeys = true; prettyPrint = true; prettyPrintIndent = " " }

        private val word = Regex("[A-Za-z_]{1,40}")
        private val country = Regex("[a-z]{2}")

        val FAVORITES = CopyKey.Words(CopyStore.SETTINGS, "favorites")
        val LIKED_PHOTOS = CopyKey.Words(CopyStore.DISPLAY, "liked_photos")
        val LANGUAGE = CopyKey.Text(CopyStore.LANGUAGE, "chosen") { it.isEmpty() || country.matches(it) }

        val KEYS: List<CopyKey<*>> = listOf(
            FAVORITES,
            CopyKey.Text(CopyStore.SETTINGS, "selected_regions") { s -> s.split(',').let { it.size <= 3 && it.all(country::matches) } },
            CopyKey.Text(CopyStore.SETTINGS, "region", country::matches),
            CopyKey.Flag(CopyStore.SETTINGS, "eq_enabled"),
            CopyKey.Text(CopyStore.SETTINGS, "eq_gains") { s -> s.split(',').map { it.toFloatOrNull() }.let { g -> g.size == EQ_BANDS.size && g.all { it != null && it in -24f..24f } } },
            CopyKey.Text(CopyStore.SETTINGS, "quality", word::matches),
            CopyKey.Text(CopyStore.SETTINGS, "buffer", word::matches),
            CopyKey.Whole(CopyStore.SETTINGS, "rec_mode", 0..2),
            CopyKey.Flag(CopyStore.SETTINGS, "rec_mode_chosen"),
            CopyKey.Flag(CopyStore.SETTINGS, "debug_mode"),
            CopyKey.Flag(CopyStore.SETTINGS, "health_scan"),
            CopyKey.Flag(CopyStore.SETTINGS, "hide_dead"),
            CopyKey.Flag(CopyStore.SETTINGS, "big_lyrics"),
            CopyKey.Whole(CopyStore.SETTINGS, "crt_level", 0..3),
            CopyKey.Flag(CopyStore.SETTINGS, "crt_band"),
            CopyKey.Flag(CopyStore.SETTINGS, "crt_jumps"),
            CopyKey.Flag(CopyStore.SETTINGS, "countries_button"),
            CopyKey.Flag(CopyStore.SETTINGS, "favorites_world"),
            CopyKey.Text(CopyStore.DISPLAY, "palette", word::matches),
            CopyKey.Text(CopyStore.DISPLAY, "segments", word::matches),
            CopyKey.Text(CopyStore.DISPLAY, "genre_dial", word::matches),
            CopyKey.Text(CopyStore.DISPLAY, "hearts", word::matches),
            CopyKey.Text(CopyStore.DISPLAY, "header_skin", word::matches),
            CopyKey.Flag(CopyStore.DISPLAY, "photos_follow"),
            CopyKey.Flag(CopyStore.DISPLAY, "buttons_left"),
            LIKED_PHOTOS,
            CopyKey.Text(CopyStore.AUDIO, "other", word::matches),
            CopyKey.Flag(CopyStore.AUDIO, "afterMusic"),
            CopyKey.Flag(CopyStore.WEATHER, "enabled"),
            CopyKey.Text(CopyStore.WEATHER, "name"),
            CopyKey.Text(CopyStore.WEATHER, "country"),
            CopyKey.Part(CopyStore.WEATHER, "lat", -90f..90f),
            CopyKey.Part(CopyStore.WEATHER, "lon", -180f..180f),
            CopyKey.Whole(CopyStore.WEATHER, "interval", 5..60),
            CopyKey.Flag(CopyStore.WEATHER, "glass"),
            CopyKey.Text(CopyStore.TRANSLATION, "language") { country.matches(it) },
            CopyKey.Text(CopyStore.TRANSLATION, "engine", word::matches),
            CopyKey.Flag(CopyStore.PLAYBACK, "rec_shuffle"),
            CopyKey.Text(CopyStore.ICON, "icon", word::matches),
            LANGUAGE,
        )

        /**
         * All of the file or nothing. [textsFit]: the library can read the texts. An unknown value is left alone; a known one
         * that is not what it should be spoils the file.
         */
        fun read(text: String, textsFit: (JsonArray) -> Boolean): Read {
            if (text.length > MOST_BYTES) return Read.Bad(Wrong.TOO_BIG)
            val o = try { JSON.parseToJsonElement(text) as? JsonObject } catch (_: Exception) { null }
            // half of a file of ours is still not somebody else's
            if (o == null) return Read.Bad(if (MARK in text.take(200)) Wrong.DAMAGED else Wrong.ALIEN)
            fun field(name: String) = o[name] as? JsonPrimitive
            if (field("app")?.contentOrNull != APP || field("what")?.contentOrNull != WHAT) return Read.Bad(Wrong.ALIEN)
            val schema = field("schema")?.intOrNull ?: return Read.Bad(Wrong.DAMAGED)
            if (schema > SCHEMA) return Read.Bad(Wrong.NEWER)
            return try { Read.Good(parts(o, ::field, textsFit)) } catch (_: Exception) { Read.Bad(Wrong.DAMAGED) }
        }

        private fun parts(o: JsonObject, field: (String) -> JsonPrimitive?, textsFit: (JsonArray) -> Boolean): SettingsCopy {
            val written = o.getValue("values") as JsonObject
            val values = KEYS.mapNotNull { k -> written[k.id]?.let { k.id to requireNotNull(k.read(it)) } }.toMap()
            val stations = JSON.decodeFromJsonElement(ListSerializer(Station.serializer()), o.getValue("stations"))
            val alarms = JSON.decodeFromJsonElement(ListSerializer(Alarm.serializer()), o.getValue("alarms"))
            val plans = JSON.decodeFromJsonElement(ListSerializer(RecPlan.serializer()), o.getValue("plans"))
            val texts = o.getValue("texts") as JsonArray
            require(stations.all { it.id.isNotBlank() && it.name.isNotBlank() })
            require(alarms.all { it.hour in 0..23 && it.minute in 0..59 && it.days.all { d -> d in 1..7 } })
            require(plans.all { it.id.isNotBlank() && it.durationMin in 1..24 * 60 && it.startMs > 0 && it.repeat in REPEATS })
            require(alarms.distinctBy { it.id }.size == alarms.size && plans.distinctBy { it.id }.size == plans.size)
            require(textsFit(texts))
            return SettingsCopy(field("version")!!.content.take(20), field("date")!!.longOrNull!!, values, stations, alarms, plans, texts)
        }

        private val MARK = "\"$APP\""
        private val REPEATS = setOf(Repeat.NONE, Repeat.DAILY, Repeat.WEEKDAYS, Repeat.WEEKLY)
    }
}
