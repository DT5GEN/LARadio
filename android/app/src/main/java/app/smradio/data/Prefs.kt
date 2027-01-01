package app.smradio.data

import app.smradio.text.Language
import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.smradio.copy.CopyKey
import app.smradio.copy.SettingsCopy
import app.smradio.playback.LastStation
import app.smradio.playback.dsp.EQ_BANDS
import app.smradio.playback.dsp.EqState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "settings")

class Prefs(private val context: Context) : CountrySelection, ListenerPrefs {
    private val favoritesKey = stringSetPreferencesKey("favorites")

    override val favorites: Flow<Set<String>> = context.settingsStore.data.map { it[favoritesKey] ?: emptySet() }

    private val eqEnabledKey = booleanPreferencesKey("eq_enabled")
    private val eqGainsKey = stringPreferencesKey("eq_gains")

    val eq: Flow<EqState> = context.settingsStore.data.map { prefs ->
        val gains = prefs[eqGainsKey]?.split(",")?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == EQ_BANDS.size } ?: List(EQ_BANDS.size) { 0f }
        EqState(prefs[eqEnabledKey] ?: true, gains)
    }

    override suspend fun saveEq(state: EqState) {
        context.settingsStore.edit { prefs ->
            prefs[eqEnabledKey] = state.enabled
            prefs[eqGainsKey] = state.gains.joinToString(",")
        }
    }

    /** the tabs until others are chosen; what the first start has set does not change with the language */
    private val firstRegions get() = Language.first(context).firstCountries
    private val selectedKey = stringPreferencesKey("selected_regions")
    /** Up to 3 regions shown as tabs, in the order the user picked them. "la" = curated Los Angeles. */
    override val selectedRegions: Flow<List<String>> = context.settingsStore.data.map(::tabsOf)
    private fun tabsOf(prefs: androidx.datastore.preferences.core.Preferences): List<String> =
        prefs[selectedKey]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(3) ?: firstRegions
    override suspend fun saveSelectedRegions(ids: List<String>) {
        context.settingsStore.edit { it[selectedKey] = ids.take(3).joinToString(",") }
    }

    private val regionKey = stringPreferencesKey("region")
    /** The open tab; the first one until another is opened by hand. */
    override val region: Flow<String> = context.settingsStore.data.map { it[regionKey] ?: tabsOf(it).firstOrNull() ?: firstRegions.first() }
    override suspend fun saveRegion(id: String) {
        context.settingsStore.edit { it[regionKey] = id }
    }

    private val qualityKey = stringPreferencesKey("quality")
    private val bufferKey = stringPreferencesKey("buffer")
    private val recModeKey = androidx.datastore.preferences.core.intPreferencesKey("rec_mode")
    /** written with every save since 0.7.0: from then on a zero in [recModeKey] is a choice ([recModeOf]) */
    private val recModeChosenKey = booleanPreferencesKey("rec_mode_chosen")
    private val debugKey = androidx.datastore.preferences.core.booleanPreferencesKey("debug_mode")
    private val healthScanKey = androidx.datastore.preferences.core.booleanPreferencesKey("health_scan")
    private val hideDeadKey = androidx.datastore.preferences.core.booleanPreferencesKey("hide_dead")
    private val bigLyricsKey = androidx.datastore.preferences.core.booleanPreferencesKey("big_lyrics")
    private val crtKey = androidx.datastore.preferences.core.intPreferencesKey("crt_level")
    private val crtBandKey = androidx.datastore.preferences.core.booleanPreferencesKey("crt_band")
    private val crtJumpsKey = androidx.datastore.preferences.core.booleanPreferencesKey("crt_jumps")
    private val countriesButtonKey = androidx.datastore.preferences.core.booleanPreferencesKey("countries_button")
    private val favoritesWorldKey = androidx.datastore.preferences.core.booleanPreferencesKey("favorites_world")

    val settings: Flow<Settings> = context.settingsStore.data.map { prefs ->
        Settings(
            quality = runCatching { QualitySetting.valueOf(prefs[qualityKey] ?: "") }.getOrDefault(QualitySetting.AUTO),
            buffer = runCatching { BufferProfile.valueOf(prefs[bufferKey] ?: "") }.getOrDefault(BufferProfile.NORMAL),
            crt = prefs[crtKey] ?: 2,
            crtBand = prefs[crtBandKey],
            crtJumps = prefs[crtJumpsKey],
            countriesButton = prefs[countriesButtonKey] ?: true,
            favoritesWorld = prefs[favoritesWorldKey] ?: false,
            recMode = recModeOf(prefs),
            debug = prefs[debugKey] ?: false,
            healthScan = prefs[healthScanKey] ?: true,
            hideDead = prefs[hideDeadKey] ?: true,
            bigLyrics = prefs[bigLyricsKey] ?: true,
        )
    }

    /**
     * "One track" was the default before 0.7.0 and got written together with any other setting: such a zero becomes
     * "whole song", the new default (D-226). "The air" could only be chosen by hand and stays.
     */
    private fun recModeOf(prefs: Preferences): Int {
        val default = Settings().recMode
        val saved = prefs[recModeKey] ?: return default
        return if (saved == 0 && prefs[recModeChosenKey] != true) default else saved
    }

    @VisibleForTesting
    internal suspend fun saveAsBefore070(recMode: Int) {
        context.settingsStore.edit { it[recModeKey] = recMode; it.remove(recModeChosenKey) }
    }

    suspend fun saveSettings(settings: Settings) {
        context.settingsStore.edit { prefs ->
            prefs[qualityKey] = settings.quality.name
            prefs[bufferKey] = settings.buffer.name
            prefs[crtKey] = settings.crt
            settings.crtBand?.let { prefs[crtBandKey] = it }
            settings.crtJumps?.let { prefs[crtJumpsKey] = it }
            prefs[countriesButtonKey] = settings.countriesButton
            prefs[favoritesWorldKey] = settings.favoritesWorld
            prefs[recModeKey] = settings.recMode
            prefs[recModeChosenKey] = true
            prefs[debugKey] = settings.debug
            prefs[healthScanKey] = settings.healthScan
            prefs[hideDeadKey] = settings.hideDead
            prefs[bigLyricsKey] = settings.bigLyrics
        }
    }

    private val lastStationKey = stringPreferencesKey("last_station")

    /** The station that played last, to bring it back after the process was killed. */
    override val lastStation: Flow<LastStation?> = context.settingsStore.data.map { LastStation.decode(it[lastStationKey]) }

    suspend fun saveLastStation(last: LastStation) {
        context.settingsStore.edit { it[lastStationKey] = last.trimmed().encode() }
    }

    private val lastRecordingKey = stringPreferencesKey("last_recording")
    private val lastSourceKey = stringPreferencesKey("last_source")

    /** What played last: the saved recording (with its position) or the radio station. */
    override val lastPlayed: Flow<LastStation?> = context.settingsStore.data.map {
        if (it[lastSourceKey] == SOURCE_RECORDING) LastStation.decode(it[lastRecordingKey]) else LastStation.decode(it[lastStationKey])
    }

    /** [last] holds "rec:" ids; the radio station stays remembered for "✕ РАДИО". */
    suspend fun saveLastRecording(last: LastStation) {
        context.settingsStore.edit {
            it[lastRecordingKey] = last.trimmed().encode()
            it[lastSourceKey] = SOURCE_RECORDING
        }
    }

    suspend fun saveLastSourceRadio() {
        context.settingsStore.edit { it[lastSourceKey] = SOURCE_RADIO }
    }

    /** The values of [keys] as they are kept, for the copy of the settings. */
    suspend fun kept(keys: List<CopyKey<*>>): Map<String, Any> {
        val all = context.settingsStore.data.first().asMap().mapKeys { it.key.name }
        return keys.mapNotNull { k -> all[k.name]?.let { k.id to it } }.toMap() + (TABS to selectedRegions.first().joinToString(","))
    }

    /** [keys] become what [copy] says; what it does not say goes back to what the app begins with. */
    suspend fun put(keys: List<CopyKey<*>>, copy: SettingsCopy) {
        context.settingsStore.edit { prefs ->
            for (k in keys) when (k) {
                is CopyKey.Text -> prefs.put(stringPreferencesKey(k.name), copy[k] as String?)
                is CopyKey.Flag -> prefs.put(booleanPreferencesKey(k.name), copy[k] as Boolean?)
                is CopyKey.Whole -> prefs.put(intPreferencesKey(k.name), copy[k] as Int?)
                is CopyKey.Part -> prefs.put(floatPreferencesKey(k.name), copy[k] as Float?)
                is CopyKey.Words -> @Suppress("UNCHECKED_CAST") prefs.put(stringSetPreferencesKey(k.name), copy[k] as Set<String>?)
            }
        }
    }

    private fun <T : Any> MutablePreferences.put(key: Preferences.Key<T>, value: T?) { if (value == null) remove(key) else set(key, value) }

    private companion object {
        const val TABS = "settings.selected_regions"
        const val SOURCE_RECORDING = "rec"
        const val SOURCE_RADIO = "radio"
    }

    override suspend fun toggleFavorite(stationId: String) {
        context.settingsStore.edit { prefs ->
            val current = prefs[favoritesKey] ?: emptySet()
            prefs[favoritesKey] = if (stationId in current) current - stationId else current + stationId
        }
    }
}
