package app.smradio.data

import kotlinx.serialization.Serializable

// Mirrors docs/CONCEPT.md section 4.3 (schemaVersion 1). Unknown fields are ignored.
@Serializable
data class Catalog(
    val schemaVersion: Int = 1,
    val generatedAt: String = "",
    val regions: List<Region> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val stations: List<Station> = emptyList(),
)

@Serializable
data class Region(
    val id: String,
    val name: String = "",
    val nameRu: String = "",
    val flag: String = "",
)

@Serializable
data class Genre(
    val id: String,
    val name: String,
    val nameRu: String = "",
    val order: Int = 0,
    val color: String = "#67ff91",
)

@Serializable
data class Station(
    val id: String,
    val name: String,
    val region: String = "la",
    val callsign: String? = null,
    val frequency: String = "WEB",
    val city: String? = null,
    val genres: List<String> = emptyList(),
    val description: String? = null,
    val logo: String? = null,
    val homepage: String? = null,
    val officialPlayer: String? = null,
    val streams: List<Stream> = emptyList(),
    val status: String = "ok",
) {
    val playable: Boolean get() = streams.isNotEmpty()
}

@Serializable
data class Stream(
    val url: String,
    val format: String = "mp3",
    val bitrate: Int? = null,
    val quality: String = "medium",
    val https: Boolean = true,
    val icy: Boolean = false,
)
