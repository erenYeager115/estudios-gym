package com.estudiosgym.app.data.model

import java.time.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Contrato de `docs/formato-datos.md` (esquema 1). */

@Serializable
data class Manifest(
    val schema: Int,
    val version: Int,
    @SerialName("generated_at") val generatedAt: String,
    val snapshot: FileRef,
    val deltas: List<FileRef> = emptyList(),
)

@Serializable
data class FileRef(
    val path: String,
    val sha256: String,
    val bytes: Long,
    val version: Int? = null,
    val count: Int? = null,
)

@Serializable
data class CatalogFile(
    val schema: Int,
    val version: Int,
    val studies: List<Study>,
    val removed: List<String> = emptyList(),
)

@Serializable
data class Study(
    val id: String,
    val source: String,
    @SerialName("source_id") val sourceId: String,
    val doi: String? = null,
    val pmid: String? = null,
    val pmcid: String? = null,
    val title: String,
    @SerialName("title_es") val titleEs: String? = null,
    val authors: String = "",
    val journal: String = "",
    val published: String,
    @SerialName("added_version") val addedVersion: Int,
    @SerialName("added_at") val addedAt: String,
    val categories: List<String> = emptyList(),
    val design: String = "unknown",
    val participants: Int? = null,
    @SerialName("duration_weeks") val durationWeeks: Double? = null,
    @SerialName("included_studies") val includedStudies: Int? = null,
    val citations: Int = 0,
    val retracted: Boolean = false,
    val score: Score,
    val summary: Summary? = null,
    val links: Links,
    val similar: List<String> = emptyList(),
    val evidence: List<Evidence> = emptyList(),
) {
    val publishedDate: LocalDate get() = LocalDate.parse(published)

    /** Título para mostrar: el traducido si existe. */
    val displayTitle: String get() = titleEs?.takeIf { it.isNotBlank() } ?: title
}

@Serializable
data class Score(
    val total: Int,
    val provisional: Boolean = false,
    val parts: List<ScorePart> = emptyList(),
)

@Serializable
data class ScorePart(
    val factor: String,
    val label: String,
    val points: Int,
    val max: Int,
)

@Serializable
data class Summary(
    @SerialName("one_line") val oneLine: String,
    val why: String = "",
    val limitations: List<String> = emptyList(),
    val source: String = "abstract",
    val model: String = "",
    @SerialName("generated_at") val generatedAt: String = "",
)

@Serializable
data class Links(
    val web: String,
    val pdf: String? = null,
)

@Serializable
data class Evidence(
    @SerialName("other_id") val otherId: String,
    val verdict: String,
    val explanation: String = "",
    @SerialName("other_is_newer") val otherIsNewer: Boolean,
    val highlight: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
)

object CatalogJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }
}
