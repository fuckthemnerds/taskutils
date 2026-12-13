package dev.taskforge.android.storage

import android.content.Context
import dev.taskforge.core.config.CustomPropertyDef
import dev.taskforge.core.config.DefaultSpaces
import dev.taskforge.core.config.SpaceDefinition
import dev.taskforge.core.config.VaultDialect
import dev.taskforge.core.model.ProjectItem
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.service.VaultSnapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class CachedVaultSnapshot(
    val storageSignature: String,
    val savedAtMillis: Long,
    val tasks: List<TaskItem> = emptyList(),
    val projects: List<ProjectItem> = emptyList(),
    val spaces: List<SpaceDefinition> = DefaultSpaces.all(),
    val properties: List<CustomPropertyDef> = emptyList(),
    val dialect: VaultDialect = VaultDialect.taskForgeDefaultPreset(),
    val scannedFiles: Int = 0
)

object VaultSnapshotCache {
    private const val CACHE_FILE_NAME = "vault_snapshot_cache_v1.json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(context: Context, expectedSignature: String): CachedVaultSnapshot? {
        return runCatching {
            val file = File(context.filesDir, CACHE_FILE_NAME)
            if (!file.exists()) return null
            val parsed = json.decodeFromString<CachedVaultSnapshot>(file.readText())
            if (parsed.storageSignature == expectedSignature) parsed else null
        }.getOrNull()
    }

    fun save(context: Context, signature: String, snapshot: VaultSnapshot) {
        runCatching {
            val payload = CachedVaultSnapshot(
                storageSignature = signature,
                savedAtMillis = System.currentTimeMillis(),
                tasks = snapshot.tasks,
                projects = snapshot.projects,
                spaces = snapshot.spaces,
                properties = snapshot.properties,
                dialect = snapshot.dialect,
                scannedFiles = snapshot.scannedFiles
            )
            val target = File(context.filesDir, CACHE_FILE_NAME)
            val tmp = File(context.filesDir, "$CACHE_FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(payload))
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }
}
