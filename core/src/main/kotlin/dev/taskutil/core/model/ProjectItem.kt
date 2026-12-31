package dev.taskutil.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ProjectType(val yamlValue: String) {
    PROJECT("project"),
    AREA("area");

    companion object {
        fun fromYaml(raw: String?): ProjectType {
            return when (raw?.trim()?.lowercase()) {
                "area" -> AREA
                else -> PROJECT
            }
        }
    }
}

@Serializable
data class ProjectItem(
    val id: String,
    val name: String,
    val type: ProjectType = ProjectType.PROJECT,
    val status: String = "active",
    val colorHex: String? = null,
    val icon: String? = null,
    val relativePath: String
)
