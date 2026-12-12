package dev.taskforge.core.config

import dev.taskforge.core.model.TaskStatus
import dev.taskforge.core.storage.NioVaultStorageAdapter
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConfigAndSpacesTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `decodes TaskForge v3 settings with 64-bit ARGB colors and preserves unknown keys`() {
        val raw = """
            {
              "schemaVersion": 1,
              "compatVersion": 1,
              "updatedAt": "2026-12-11T21:21:18.383463Z",
              "educationLifecycle": {
                "educationOnboardingCompletedAtMs": 1797023977757
              },
              "customThirdPartyPlugin": {
                "keepMe": true
              },
              "taskNotes": {
                "task_notes_default_folder": "Tasks",
                "task_notes_field_status": "status",
                "use_task_notes_as_default": true
              }
            }
        """.trimIndent()

        val decoded = VaultSettingsCodec.decode(raw)
        assertEquals("Tasks", decoded.taskNotes.task_notes_default_folder)

        val reencoded = VaultSettingsCodec.encode(decoded)
        assertTrue(reencoded.contains("1797023977757"))
        assertTrue(reencoded.contains("customThirdPartyPlugin"))
        assertTrue(reencoded.contains("keepMe"))
    }

    @Test
    fun `initializes TaskForge Settings, generates dialect and spaces, and enforces quarantine on broken JSON`() = runBlocking {
        val storage = NioVaultStorageAdapter(tempDir)
        val manager = VaultConfigManager(storage)

        val initLoaded = manager.initializeVaultSettings("taskforge")
        assertEquals("taskforge", initLoaded.dialect.presetName)
        assertEquals(6, initLoaded.spaces.size)
        assertIs<SettingsHealth.Healthy>(initLoaded.health)
        assertTrue(Files.exists(tempDir.resolve("TaskForge/Settings/dialect.json")))
        assertTrue(Files.exists(tempDir.resolve("TaskForge/Settings/spaces.json")))
        assertTrue(Files.exists(tempDir.resolve("TaskForge/Settings/agents.md")))

        // Delete a space via tombstone
        assertTrue(manager.deleteSpace("cancelled"))
        val afterDelete = manager.loadState()
        assertEquals(5, afterDelete.spaces.size)
        assertTrue(Files.exists(tempDir.resolve("TaskForge/Settings/space-deletions.json")))

        // Break settings.json -> Quarantine
        Files.writeString(tempDir.resolve("TaskForge/Settings/settings.json"), "{ invalid json")
        val quarantined = manager.loadState()
        assertIs<SettingsHealth.Quarantined>(quarantined.health)
    }

    @Test
    fun `parses TaskForge space JSON with unsigned ARGB color and TaskStatus prefixes`() {
        val todaySpaceJson = """
            {
              "id": "default-today",
              "slug": "today",
              "schemaVersion": 2,
              "name": "Today",
              "displayOrder": 0,
              "hidden": false,
              "icon": "today",
              "color": 4292131657,
              "sections": [
                {
                  "id": "primary",
                  "kind": "taskQuery",
                  "query": {
                    "filterGroups": [
                      {
                        "conditions": [
                          { "type": "status", "operator": "not_equals", "value": "TaskStatus.done" }
                        ],
                        "matchMode": "all"
                      }
                    ],
                    "filterGroupsMatchMode": "all"
                  }
                }
              ]
            }
        """.trimIndent()

        val decoded = VaultSettingsCodec.json.decodeFromString<SpaceDefinition>(todaySpaceJson)
        assertEquals(4292131657L, decoded.color)
        assertEquals(TaskStatus.DONE, TaskStatus.fromAny("TaskStatus.done"))
    }
}
