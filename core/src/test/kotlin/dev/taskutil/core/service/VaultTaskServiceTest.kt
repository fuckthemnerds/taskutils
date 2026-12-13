package dev.taskutil.core.service

import dev.taskutil.core.config.SpaceEvaluator
import dev.taskutil.core.model.KanbanGroupBy
import dev.taskutil.core.model.NewTaskRequest
import dev.taskutil.core.model.TaskUtilException
import dev.taskutil.core.model.RecurrenceFrequency
import dev.taskutil.core.model.RecurrenceRule
import dev.taskutil.core.model.SmartView
import dev.taskutil.core.model.TaskFilter
import dev.taskutil.core.model.TaskStatus
import dev.taskutil.core.storage.NioVaultStorageAdapter
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class VaultTaskServiceTest {

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `vault service scans YAML projects, YAML tasks, inline tasks, and handles recurrence`() = runBlocking {
        Files.createDirectories(tempDir.resolve("Legacy/Projects"))
        Files.createDirectories(tempDir.resolve("Legacy/Items"))
        Files.createDirectories(tempDir.resolve(".obsidian"))

        // Should be ignored
        Files.writeString(tempDir.resolve(".obsidian/ignored.md"), "- [ ] Should not appear\n")

        Files.writeString(
            tempDir.resolve("Legacy/Projects/Uniwersytet.md"),
            """
            ---
            type: area
            id: p-uni
            status: active
            color: "#a855f7"
            created: 2026-09-22
            ---
            """.trimIndent()
        )

        Files.writeString(
            tempDir.resolve("Studia.md"),
            "# Studia\n- [ ] Weekly review 🔁 every week 📅 2026-12-11 [[Uniwersytet]]\n"
        )

        val service = VaultTaskService(NioVaultStorageAdapter(tempDir))
        val created = service.createTask(
            NewTaskRequest(
                title = "Birthday",
                dueDate = "2026-12-11",
                project = "Uniwersytet",
                recurrence = RecurrenceRule(RecurrenceFrequency.YEARLY, 1)
            ),
            now = LocalDateTime.of(2026, 12, 11, 10, 0, 0)
        )

        val projects = service.listProjects(forceRefresh = true)
        assertEquals(1, projects.size)
        assertEquals("#a855f7", projects.first().colorHex)

        val todayTasks = service.listTasks(TaskFilter(smartView = SmartView.ALL))
        assertEquals(2, todayTasks.size)

        // Complete recurring YAML task -> stays TODO and advances 1 year
        val afterYamlComplete = service.completeTask(created.id, LocalDateTime.of(2026, 12, 11, 12, 0, 0))
        assertEquals(TaskStatus.TODO, afterYamlComplete.status)
        assertEquals("2027-12-11", afterYamlComplete.dueDate)

        // Complete recurring inline task -> marks old line done and inserts next occurrence
        val inlineTask = service.listTasks().first { it.isInline }
        val nextInline = service.completeTask(inlineTask.id, LocalDateTime.of(2026, 12, 11, 12, 0, 0))
        assertEquals(TaskStatus.TODO, nextInline.status)
        assertEquals("2026-12-18", nextInline.dueDate)

        val studiaContent = Files.readString(tempDir.resolve("Studia.md"))
        assertTrue(studiaContent.contains("- [ ] Weekly review"))
        assertTrue(studiaContent.contains("[due:: 2026-12-18]"))
        assertTrue(studiaContent.contains("- [x] Weekly review"))
        assertTrue(studiaContent.contains("[completion:: 2026-12-11]"))
        assertTrue(Files.exists(tempDir.resolve("taskutil/Birthday.md")))

        val kanban = service.buildKanban(KanbanGroupBy.PROJECT)
        assertTrue(kanban.any { it.title == "Uniwersytet" && it.tasks.isNotEmpty() })

        val agenda = service.getCalendarAgenda(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 18))
        assertNotNull(agenda.first().tasks.firstOrNull { it.title.contains("Weekly review") })

        // Sync-conflict and hidden folder write-target rejection
        val errConflict = kotlin.runCatching {
            service.createTask(
                NewTaskRequest(
                    title = "Should fail",
                    inlineFileRelativePath = "Notes.sync-conflict-20261212-120000.md"
                )
            )
        }.exceptionOrNull()
        assertTrue(errConflict is TaskUtilException)

        val errSettings = kotlin.runCatching {
            service.createTask(
                NewTaskRequest(
                    title = "Should fail 2",
                    inlineFileRelativePath = "taskutil/Settings/notes.md"
                )
            )
        }.exceptionOrNull()
        assertTrue(errSettings is TaskUtilException)

        // New KanbanGroupBy modes & Metadata summaries
        val priorityBoard = service.buildKanban(KanbanGroupBy.PRIORITY)
        assertTrue(priorityBoard.any { it.key == "high" })
        val dueBoard = service.buildKanban(KanbanGroupBy.DUE_DATE)
        assertTrue(dueBoard.any { it.key == "__today__" })

        val snap = service.getSnapshot()
        val projSummary = TaskQueryEngine.summarizeProjects(snap.tasks, snap.projects)
        assertTrue(projSummary.any { it.name.equals("Uniwersytet", ignoreCase = true) && it.openCount >= 1 })
        val sections = SpaceEvaluator.groupTasks(snap.tasks, "happensDate", LocalDate.of(2026, 12, 11))
        assertTrue(sections.isNotEmpty())
    }
}
