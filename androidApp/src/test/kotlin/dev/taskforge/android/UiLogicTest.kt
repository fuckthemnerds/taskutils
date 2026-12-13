package dev.taskforge.android

import androidx.compose.ui.graphics.Color
import dev.taskforge.android.notifications.ReminderScheduler
import dev.taskforge.android.storage.AndroidVaultStorageFactory
import dev.taskforge.android.ui.TaskForgeUiState
import dev.taskforge.android.ui.parseHexColor
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.model.TaskSource
import dev.taskforge.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class UiLogicTest {
    @Test
    fun `parseHexColor parses BeautyTasks project hex colors`() {
        assertEquals(Color(0xFFA855F7), parseHexColor("#a855f7"))
        assertEquals(Color(0xFFEC4899), parseHexColor("#ec4899"))
        assertEquals(Color(0xFF8B5CF6), parseHexColor("invalid"))
    }

    @Test
    fun `uiState computes overdue count accurately`() {
        val yesterday = LocalDate.now().minusDays(1).toString()
        val tomorrow = LocalDate.now().plusDays(1).toString()
        val state = TaskForgeUiState(
            allTasks = listOf(
                TaskItem(
                    id = "1",
                    title = "Overdue",
                    status = TaskStatus.TODO,
                    dueDate = yesterday,
                    source = TaskSource.YamlFile("BeautyTasks/Items/1.md")
                ),
                TaskItem(
                    id = "2",
                    title = "Future",
                    status = TaskStatus.TODO,
                    dueDate = tomorrow,
                    source = TaskSource.YamlFile("BeautyTasks/Items/2.md")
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
}
