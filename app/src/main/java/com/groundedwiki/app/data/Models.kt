package com.groundedwiki.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AskRequest(
    val query: String,
    val language: String = "en",
    val limit: Int = 3,
)

@Serializable
data class Snapshot(
    val archive: String = "",
    val title: String = "",
    val date: String = "",
    val uuid: String = "",
)

@Serializable
data class Citation(
    val article: String = "",
    val section: String = "",
    @SerialName("section_path") val sectionPath: String = "",
    val path: String = "",
    val anchor: String? = null,
    val url: String = "",
    @SerialName("source_url") val sourceUrl: String = "",
    @SerialName("snapshot_uuid") val snapshotUuid: String = "",
    @SerialName("snapshot_date") val snapshotDate: String = "",
)

@Serializable
data class AnswerImage(
    val path: String = "",
    val url: String = "",
    val kind: String = "",
    val caption: String = "",
    val alt: String = "",
    val license: String = "unknown",
    val attribution: String = "",
)

@Serializable
data class AnswerFormula(
    val tex: String = "",
    val mathml: String = "",
    val alt: String = "",
    val media: AnswerImage? = null,
)

@Serializable
data class AnswerTable(
    val headers: List<List<String>> = emptyList(),
    val cells: List<String> = emptyList(),
    val caption: String = "",
)

@Serializable
data class AnswerUnit(
    @SerialName("unit_type") val unitType: String = "",
    val text: String = "",
    val citation: Citation = Citation(),
    val images: List<AnswerImage> = emptyList(),
    val formulas: List<AnswerFormula> = emptyList(),
    val table: AnswerTable? = null,
)

@Serializable
data class NearbyArticle(
    val title: String = "",
    val path: String = "",
    val url: String = "",
    val snippet: String = "",
)

@Serializable
data class AskResponse(
    val query: String = "",
    val language: String = "en",
    val snapshot: Snapshot = Snapshot(),
    val refused: Boolean = false,
    val reason: String? = null,
    val units: List<AnswerUnit> = emptyList(),
    val nearby: List<NearbyArticle> = emptyList(),
)

@Serializable
data class ArchiveInfo(
    val path: String = "",
    val title: String = "",
    val language: String = "",
    @SerialName("snapshot_date") val snapshotDate: String = "",
    val flavour: String = "",
    val uuid: String = "",
    @SerialName("article_count") val articleCount: Int = 0,
)

@Serializable
data class HealthResponse(
    val status: String = "",
    val version: String = "",
    val archive: ArchiveInfo = ArchiveInfo(),
)

@Serializable
data class ApiErrorBody(
    val error: ApiErrorDetail? = null,
)

@Serializable
data class ApiErrorDetail(
    val code: String? = null,
    val message: String? = null,
)

data class ChatMessage(
    val id: Long,
    val role: Role,
    val text: String,
    val answer: AskResponse? = null,
    val error: String? = null,
) {
    enum class Role { USER, ASSISTANT }
}
