package dev.taskutil.android

import androidx.compose.ui.graphics.Color
import dev.taskutil.android.notifications.ReminderScheduler
import dev.taskutil.android.storage.AndroidVaultStorageFactory
import dev.taskutil.android.ui.TaskUtilUiState
import dev.taskutil.android.ui.parseHexColor
import dev.taskutil.android.ui.uiStatusOptionsFor
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskSource
import dev.taskutil.core.model.TaskStatus
import dev.taskutil.core.parser.YamlTaskCodec
import dev.taskutil.core.service.TaskQueryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class UiLogicTest {
    @Test
    fun `parseHexColor parses Legacy project hex colors`() {
        assertEquals(Color(0xFFA855F7), parseHexColor("#a855f7"))
        assertEquals(Color(0xFFEC4899), parseHexColor("#ec4899"))
        assertEquals(Color(0xFF0F62FE), parseHexColor("invalid"))
    }

    @Test
    fun `uiState computes overdue count accurately`() {
        val yesterday = LocalDate.now().minusDays(1).toString()
        val tomorrow = LocalDate.now().plusDays(1).toString()
        val state = TaskUtilUiState(
            allTasks = listOf(
                TaskItem(
                    id = "1",
                    title = "Overdue",
                    status = TaskStatus.TODO,
                    dueDate = yesterday,
                    source = TaskSource.YamlFile("Legacy/Items/1.md")
                ),
                TaskItem(
                    id = "2",
                    title = "Future",
                    status = TaskStatus.TODO,
                    dueDate = tomorrow,
                    source = TaskSource.YamlFile("Legacy/Items/2.md")
                )
            )
        )
        assertEquals(1, state.overdueCount)
    }

    @Test
    fun `resolveExternalDocId resolves primary storage path`() {
        assertEquals(
            "/storage/emulated/0/Obsidian/MyVault",
            AndroidVaultStorageFactory.resolveExternalDocId("primary:Obsidian/MyVault", "/storage/emulated/0")
        )
        assertEquals(
            "/storage/emulated/0",
            AndroidVaultStorageFactory.resolveExternalDocId("primary:", "/storage/emulated/0")
        )
    }

    @Test
    fun `ReminderScheduler computeTriggerDateTime resolves reminder, due, and scheduled dates`() {
        val zone = ZoneOffset.UTC
        val base = TaskItem(
            id = "t-1",
            title = "Test",
            status = TaskStatus.TODO,
            source = TaskSource.YamlFile("Tasks/t-1.md")
        )

        assertEquals(
            LocalDateTime.of(2026, 12, 14, 18, 30),
            ReminderScheduler.computeTriggerDateTime(base.copy(reminderAt = "2026-12-14T18:30"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 14, 18, 30),
            ReminderScheduler.computeTriggerDateTime(base.copy(reminderAt = "2026-12-14 18:30"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 14, 9, 0),
            ReminderScheduler.computeTriggerDateTime(base.copy(reminderAt = "2026-12-14"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 14, 18, 30),
            ReminderScheduler.computeTriggerDateTime(base.copy(reminderAt = "2026-12-14T18:30:00Z"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 15, 14, 0),
            ReminderScheduler.computeTriggerDateTime(base.copy(dueDate = "2026-12-15", dueTime = "14:00"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 15, 16, 45),
            ReminderScheduler.computeTriggerDateTime(base.copy(scheduledDate = "2026-12-15", scheduledTime = "16:45"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 15, 16, 45),
            ReminderScheduler.computeTriggerDateTime(
                base.copy(dueDate = "2026-12-16", scheduledDate = "2026-12-15", scheduledTime = "16:45"),
                zone
            )
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 16, 9, 0),
            ReminderScheduler.computeTriggerDateTime(base.copy(dueDate = "2026-12-16"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 17, 9, 0),
            ReminderScheduler.computeTriggerDateTime(base.copy(scheduledDate = "2026-12-17"), zone)
        )
        assertNull(ReminderScheduler.computeTriggerDateTime(base, zone))
    }

    @Test
    fun `uiStatusOptionsFor returns primary statuses and preserves legacy current status`() {
        assertEquals(
            listOf(
                TaskStatus.TODO,
                TaskStatus.IN_PROGRESS,
                TaskStatus.ON_HOLD,
                TaskStatus.DONE,
                TaskStatus.CANCELLED
            ),
            uiStatusOptionsFor(TaskStatus.TODO, includeTerminal = true)
        )
        assertEquals(
            listOf(
                TaskStatus.TODO,
                TaskStatus.IN_PROGRESS,
                TaskStatus.ON_HOLD
            ),
            uiStatusOptionsFor(TaskStatus.TODO, includeTerminal = false)
        )
        assertEquals(
            listOf(
                TaskStatus.TODO,
                TaskStatus.IN_PROGRESS,
                TaskStatus.ON_HOLD,
                TaskStatus.DONE,
                TaskStatus.CANCELLED,
                TaskStatus.DEFERRED
            ),
            uiStatusOptionsFor(TaskStatus.DEFERRED, includeTerminal = true)
        )
        assertEquals(
            listOf(
                TaskStatus.TODO,
                TaskStatus.IN_PROGRESS,
                TaskStatus.ON_HOLD,
                TaskStatus.DEFERRED
            ),
            uiStatusOptionsFor(TaskStatus.DEFERRED, includeTerminal = false)
        )
    }

    @Test
    fun `YamlTaskCodec parseProject and summarizeProjects preserve custom icon`() {
        val md = """
            ---
            type: project
            color: "#a855f7"
            icon: "🚀"
            ---
            Notes
        """.trimIndent()
        val parsed = YamlTaskCodec.parseProject("Projects/Launch.md", md)
        assertEquals("🚀", parsed?.icon)

        val buckets = TaskQueryEngine.summarizeProjects(
            tasks = listOf(
                TaskItem(
                    id = "t-1",
                    title = "Ship it",
                    status = TaskStatus.TODO,
                    project = "Launch",
                    source = TaskSource.YamlFile("Tasks/t-1.md")
                )
            ),
            projects = listOfNotNull(parsed)
        )
        assertEquals(1, buckets.size)
        assertEquals("🚀", buckets.first().icon)
    }
}
