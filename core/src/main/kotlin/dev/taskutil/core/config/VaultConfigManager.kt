package dev.taskutil.core.config

import dev.taskutil.core.model.ErrorCode
import dev.taskutil.core.model.TaskUtilException
import dev.taskutil.core.storage.VaultStorageAdapter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant

sealed class SettingsHealth {
    data object Healthy : SettingsHealth()
    data class Quarantined(val filePath: String, val reason: String) : SettingsHealth()
}

data class LoadedVaultConfig(
    val settings: VaultSettings,
    val dialect: VaultDialect,
    val spaces: List<SpaceDefinition>,
    val spaceDeletions: List<SpaceDeletionRecord>,
    val parentCascade: Map<String, String>,
    val properties: List<CustomPropertyDef>,
    val health: SettingsHealth
)

class VaultConfigManager(
    private val storage: VaultStorageAdapter
) {
    private val json = VaultSettingsCodec.json

    suspend fun loadState(hasLegacyFolderHint: Boolean? = null): LoadedVaultConfig {
        val settingsPath = when {
            storage.readText(SETTINGS_FILE) != null -> SETTINGS_FILE
            storage.readText(LEGACY_PRIOR_SETTINGS_FILE) != null -> LEGACY_PRIOR_SETTINGS_FILE
            storage.readText(LEGACY_SETTINGS_FILE) != null -> LEGACY_SETTINGS_FILE
            else -> null
        }

        // Check dialect.json quarantine marker if present
        val dialectRaw = storage.readText(DIALECT_FILE)
        var dialectQuarantinedReason: String? = null
        if (!dialectRaw.isNullOrBlank()) {
            runCatching {
                val obj = json.parseToJsonElement(dialectRaw).jsonObject
                val isQuarantined = obj["quarantined"]?.jsonPrimitive?.booleanOrNull == true
                val ver = obj["dialect_version"]?.jsonPrimitive?.intOrNull
                if (isQuarantined || ver == 0) {
                    dialectQuarantinedReason = "dialect.json carries quarantine marker (dialect_version=0)"
                }
            }
        }

        if (settingsPath == null) {
            val useLegacy = hasLegacyFolderHint ?: detectLegacy()
            val settings = if (useLegacy) VaultSettingsCodec.legacySettings() else VaultSettings()
            val dialect = if (useLegacy) VaultDialect.legacyPreset() else VaultDialect.taskUtilDefaultPreset()
            val health = if (dialectQuarantinedReason != null) {
                SettingsHealth.Quarantined(DIALECT_FILE, dialectQuarantinedReason!!)
            } else {
                SettingsHealth.Healthy
            }
            val spaces = loadSpacesFromDisk(emptyList())
            return LoadedVaultConfig(
                settings = settings,
                dialect = dialect,
                spaces = spaces,
                spaceDeletions = emptyList(),
                parentCascade = loadParentCascade(),
                properties = loadProperties(),
                health = health
            )
        }

        val rawText = storage.readText(settingsPath).orEmpty()
        if (rawText.isBlank()) {
            return LoadedVaultConfig(
                settings = VaultSettings(),
                dialect = VaultDialect.taskUtilDefaultPreset(),
                spaces = loadSpacesFromDisk(emptyList()),
                spaceDeletions = emptyList(),
                parentCascade = loadParentCascade(),
                properties = loadProperties(),
                health = SettingsHealth.Quarantined(settingsPath, "settings.json was empty")
            )
        }

        val parsedSettings = try {
            VaultSettingsCodec.decode(rawText)
        } catch (e: Exception) {
            return LoadedVaultConfig(
                settings = VaultSettings(),
                dialect = VaultDialect.taskUtilDefaultPreset(),
                spaces = DefaultSpaces.all(),
                spaceDeletions = emptyList(),
                parentCascade = emptyMap(),
                properties = emptyList(),
                health = SettingsHealth.Quarantined(settingsPath, e.message ?: "Invalid JSON")
            )
        }

        val health = if (dialectQuarantinedReason != null) {
            SettingsHealth.Quarantined(DIALECT_FILE, dialectQuarantinedReason!!)
        } else {
            SettingsHealth.Healthy
        }

        val deletions = loadSpaceDeletions()
        val spaces = loadSpacesFromDisk(deletions)
        val dialect = VaultDialect.fromSettings(parsedSettings, settingsPresentOnDisk = true)

        return LoadedVaultConfig(
            settings = parsedSettings,
            dialect = dialect,
            spaces = spaces,
            spaceDeletions = deletions,
            parentCascade = loadParentCascade(),
            properties = loadProperties(),
            health = health
        )
    }

    suspend fun initializeVaultSettings(preset: String? = null): LoadedVaultConfig {
        val useLegacy = when (preset?.lowercase()) {
            "legacy", "beauty", "beautytasks" -> true
            else -> false
        }
        val settings = if (useLegacy) VaultSettingsCodec.legacySettings() else VaultSettings()
        val dialect = VaultDialect.fromSettings(settings, settingsPresentOnDisk = true)
        storage.writeText(SETTINGS_FILE, VaultSettingsCodec.encode(settings))

        val defaultSpaces = DefaultSpaces.all()
        for (sp in defaultSpaces) {
            storage.writeText("$SPACES_DIR/${sp.slug}.json", json.encodeToString(sp))
        }
        regenerateAgentFiles(settings, dialect, defaultSpaces)
        return loadState(useLegacy)
    }

    suspend fun saveSettings(settings: VaultSettings) {
        val updated = settings.copy(updatedAt = Instant.now().toString())
        storage.writeText(SETTINGS_FILE, VaultSettingsCodec.encode(updated))
        val state = loadState()
        regenerateAgentFiles(updated, state.dialect, state.spaces)
    }

    suspend fun saveSpace(space: SpaceDefinition): SpaceDefinition {
        validateSpaceSlug(space.slug)
        val updated = space.copy(modifiedAt = System.currentTimeMillis())
        storage.writeText("$SPACES_DIR/${updated.slug}.json", json.encodeToString(updated))
        val state = loadState()
        regenerateAgentFiles(state.settings, state.dialect, state.spaces)
        return updated
    }

    suspend fun deleteSpace(idOrSlug: String): Boolean {
        val state = loadState()
        val target = state.spaces.firstOrNull {
            it.id.equals(idOrSlug, ignoreCase = true) || it.slug.equals(idOrSlug, ignoreCase = true)
        } ?: return false
        validateSpaceSlug(target.slug)

        val deletions = state.spaceDeletions.toMutableList()
        deletions.removeAll { it.id == target.id || it.slug == target.slug }
        deletions.add(SpaceDeletionRecord(id = target.id, slug = target.slug, deletedAt = System.currentTimeMillis()))
        storage.writeText(SPACE_DELETIONS_FILE, json.encodeToString(deletions))
        storage.delete("$SPACES_DIR/${target.slug}.json")

        val refreshed = loadState()
        regenerateAgentFiles(refreshed.settings, refreshed.dialect, refreshed.spaces)
        return true
    }

    suspend fun saveParentCascade(cascade: Map<String, String>) {
        if (cascade.isEmpty()) {
            storage.delete(PARENT_CASCADE_FILE)
        } else {
            storage.writeText(PARENT_CASCADE_FILE, json.encodeToString(cascade))
        }
    }

    suspend fun saveProperties(properties: List<CustomPropertyDef>) {
        storage.writeText(PROPERTIES_FILE, json.encodeToString(properties))
    }

    suspend fun regenerateAgentFiles(
        settings: VaultSettings,
        dialect: VaultDialect,
        spaces: List<SpaceDefinition>
    ) {
        if (!settings.agentContract.agent_files_generate_enabled) {
            storage.delete(DIALECT_FILE)
            storage.delete(SPACES_INDEX_FILE)
            storage.delete(AGENTS_MD_FILE)
            return
        }
        val nowIso = Instant.now().toString()
        storage.writeText(DIALECT_FILE, json.encodeToString(dialect.toDialectJsonObject(nowIso)))
        storage.writeText(SPACES_INDEX_FILE, json.encodeToString(buildSpacesIndexJson(spaces, dialect, nowIso)))
        storage.writeText(AGENTS_MD_FILE, buildAgentsGuide(dialect, spaces, nowIso))
    }

    private suspend fun detectLegacy(): Boolean {
        val files = storage.listFiles("Legacy/Items", recursive = false)
        return files.isNotEmpty()
    }

    private suspend fun loadSpacesFromDisk(deletions: List<SpaceDeletionRecord>): List<SpaceDefinition> {
        val spaceFiles = storage.listFiles(SPACES_DIR, recursive = false)
            .filter { it.relativePath.endsWith(".json", ignoreCase = true) }

        if (spaceFiles.isEmpty()) {
            return DefaultSpaces.all().filterNot { isDeleted(it, deletions) }
        }

        val loaded = mutableListOf<SpaceDefinition>()
        for (entry in spaceFiles) {
            val raw = storage.readText(entry.relativePath) ?: continue
            runCatching { json.decodeFromString<SpaceDefinition>(raw) }.getOrNull()?.let { sp ->
                if (!isDeleted(sp, deletions)) {
                    loaded.add(sp)
                }
            }
        }
        return loaded.sortedWith(compareBy<SpaceDefinition> { it.displayOrder }.thenBy { it.name.lowercase() })
    }

    private fun isDeleted(space: SpaceDefinition, deletions: List<SpaceDeletionRecord>): Boolean {
        val record = deletions.firstOrNull { it.id == space.id || it.slug == space.slug } ?: return false
        val modified = space.modifiedAt ?: 0L
        return record.deletedAt >= modified
    }

    private suspend fun loadSpaceDeletions(): List<SpaceDeletionRecord> {
        val raw = storage.readText(SPACE_DELETIONS_FILE) ?: return emptyList()
        return runCatching { json.decodeFromString<List<SpaceDeletionRecord>>(raw) }.getOrDefault(emptyList())
    }

    private suspend fun loadParentCascade(): Map<String, String> {
        val raw = storage.readText(PARENT_CASCADE_FILE) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }

    private suspend fun loadProperties(): List<CustomPropertyDef> {
        val raw = storage.readText(PROPERTIES_FILE) ?: return emptyList()
        return runCatching { json.decodeFromString<List<CustomPropertyDef>>(raw) }.getOrDefault(emptyList())
    }

    private fun validateSpaceSlug(slug: String) {
        if (!VALID_SLUG_REGEX.matches(slug)) {
            throw TaskUtilException(
                ErrorCode.INVALID_VALUE,
                "Invalid space slug '$slug': must match ${VALID_SLUG_REGEX.pattern}"
            )
        }
    }

    private fun buildSpacesIndexJson(
        spaces: List<SpaceDefinition>,
        dialect: VaultDialect,
        generatedAt: String
    ): JsonObject = buildJsonObject {
        put("app_version", APP_VERSION)
        put("generated_at", generatedAt)
        put("schema_version", 1)
        putJsonArray("spaces") {
            for (sp in spaces) {
                add(buildJsonObject {
                    put("id", sp.slug)
                    put("space_id", sp.id)
                    put("name", sp.name)
                    put("display_name", sp.name)
                    put("display_order", sp.displayOrder)
                    put("hidden", sp.hidden)
                    put("icon", sp.icon)
                    sp.color?.let { put("color", it) }
                    putJsonObject("add_recipe") {
                        putJsonObject("defaults") {
                            putJsonArray("tags") { sp.defaultTags.forEach { add(JsonPrimitive(it)) } }
                            putJsonArray("contexts") { sp.defaultContexts.forEach { add(JsonPrimitive(it)) } }
                            putJsonArray("projects") { sp.defaultProjects.forEach { add(JsonPrimitive(it)) } }
                        }
                        putJsonObject("target") {
                            put("kind", if (dialect.newTaskDefaults.useYamlNotesAsDefault) "yaml" else "inline")
                            put("folder", dialect.yamlNotes.folder)
                        }
                    }
                    put("sections", json.encodeToJsonElement(JsonArray.serializer(), buildJsonArray {
                        sp.sections.forEach { add(json.encodeToJsonElement(SpaceSection.serializer(), it)) }
                    }))
                })
            }
        }
    }

    private fun buildAgentsGuide(dialect: VaultDialect, spaces: List<SpaceDefinition>, nowIso: String): String {
        return """
            # Agents Guide — TaskUtil Vault
            <!-- taskutil:generated-by app=TaskUtil version=$APP_VERSION schema=1 -->
            <!-- taskutil:generated-at $nowIso -->

            - Dialect preset: `${dialect.presetName}`
            - YamlNotes task-files folder: `${dialect.yamlNotes.folder}/` (status key: `${dialect.yamlNotes.fieldNames.status}`)
            - Inline default file: `${dialect.newTaskDefaults.inlineFile}` (format: `${dialect.inline.writeFormat.name.lowercase()}`, e.g. `[due:: YYYY-MM-DD]`)
            - Spaces (${spaces.size}): ${spaces.joinToString(", ") { "`${it.slug}`" }}
            - Prefer `taskutil` CLI / MCP tools (`query_tasks`, `add_task`, `update_task`, `complete_task`) over raw edits.
        """.trimIndent() + "\n"
    }

    companion object {
        const val APP_VERSION = "1.0.0"
        private val VALID_SLUG_REGEX = Regex("^[a-z0-9][a-z0-9_-]*$")
        const val SETTINGS_DIR = "taskutil/Settings"
        const val SETTINGS_FILE = "$SETTINGS_DIR/settings.json"
        const val LEGACY_PRIOR_SETTINGS_FILE = "TaskForge/Settings/settings.json"
        const val LEGACY_SETTINGS_FILE = ".taskutil/settings.json"
        const val SPACES_DIR = "$SETTINGS_DIR/spaces"
        const val SPACE_DELETIONS_FILE = "$SETTINGS_DIR/space-deletions.json"
        const val PARENT_CASCADE_FILE = "$SETTINGS_DIR/parent-cascade.json"
        const val PROPERTIES_FILE = "$SETTINGS_DIR/properties.json"
        const val DIALECT_FILE = "$SETTINGS_DIR/dialect.json"
        const val SPACES_INDEX_FILE = "$SETTINGS_DIR/spaces.json"
        const val AGENTS_MD_FILE = "$SETTINGS_DIR/agents.md"
    }
}
