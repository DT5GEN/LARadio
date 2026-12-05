package app.smradio.ai

import app.smradio.io.writeTextAtomically
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/** The connected services (the hidden "AI services" screen). */
interface AiConfigStore {
    val config: StateFlow<AiConfig>
    fun save(config: AiConfig)
}

/** An answer about a song, kept with it: opening it again costs nothing and works offline. */
@Serializable
data class SongNote(
    val text: String,
    val sources: List<AiSource> = emptyList(),
    /** the name of the service that answered and its model */
    val service: String = "",
    val model: String = "",
    val timeMs: Long = 0,
)

interface SongNotesStore {
    fun get(key: String): SongNote?
    fun put(key: String, note: SongNote)
}

private val json = Json { ignoreUnknownKeys = true }

/** A failed save keeps the old file; the in-memory value stays, so the screen is not affected. */
private fun File.writeSafely(text: String) {
    try {
        writeTextAtomically(text)
    } catch (_: java.io.IOException) {
    }
}

/** `filesDir/ai.json`; the keys never leave the phone (excluded from backup in backup_rules / data_extraction_rules). */
class FileAiConfigStore(private val file: File) : AiConfigStore {
    private val _config = MutableStateFlow(
        try { if (file.isFile) json.decodeFromString(AiConfig.serializer(), file.readText()) else AiConfig() } catch (_: Throwable) { AiConfig() },
    )
    override val config: StateFlow<AiConfig> = _config.asStateFlow()

    @Synchronized override fun save(config: AiConfig) {
        _config.value = config
        file.writeSafely(json.encodeToString(AiConfig.serializer(), config))
    }
}

/** `filesDir/song-notes.json`: answer per "song|kind|language". */
class FileSongNotes(private val file: File) : SongNotesStore {
    private val serializer = MapSerializer(String.serializer(), SongNote.serializer())
    private var map: Map<String, SongNote> =
        try { if (file.isFile) json.decodeFromString(serializer, file.readText()) else emptyMap() } catch (_: Throwable) { emptyMap() }

    @Synchronized override fun get(key: String): SongNote? = map[key]

    @Synchronized override fun put(key: String, note: SongNote) {
        map = map + (key to note)
        file.writeSafely(json.encodeToString(serializer, map))
    }
}
