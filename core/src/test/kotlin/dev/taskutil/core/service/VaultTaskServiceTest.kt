package dev.taskutil.core.service

import dev.taskutil.core.config.SpaceEvaluator
import dev.taskutil.core.model.ErrorCode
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
        assertTrue(studiaContent.contains("📅 2026-12-18"))
        assertTrue(studiaContent.contains("- [x] Weekly review"))
        assertTrue(studiaContent.contains("✅ 2026-12-11"))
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

    @Test
    fun `protects body on convert, preserves same-path move, avoids overwrite, and guards bulk and block ops`() = runBlocking {
        val storage = NioVaultStorageAdapter(tempDir)
        val service = VaultTaskService(storage)

        val withBody = service.createTask(
            NewTaskRequest(title = "Body Task", description = "Important notes", projects = listOf("Work", "Q4"))
        )
        val lossy = kotlin.runCatching { service.convertTask(withBody.id) }.exceptionOrNull() as? TaskUtilException
        assertNotNull(lossy)
        assertEquals(ErrorCode.LOSSY_CONVERSION, lossy.code)

        // Multi-project filtering
        assertEquals(1, service.listTasks(TaskFilter(project = "Q4")).size)

        // Same-path move preserves file
        val movedSame = service.moveTask(withBody.id, "taskutil")
        assertTrue(Files.exists(tempDir.resolve(movedSame.source.relativePath)))

        // createNote refuses overwrite
        service.noteService.createNote("Ideas", "First")
        val dupNote = kotlin.runCatching { service.noteService.createNote("Ideas", "Second") }.exceptionOrNull() as? TaskUtilException
        assertEquals(ErrorCode.ALREADY_EXISTS, dupNote?.code)

        // moveTask section heading matches whole line
        Files.writeString(tempDir.resolve("Targets.md"), "## Tasks Archive\n- [ ] Old\n\n## Tasks\n")
        val inline = service.createTask(NewTaskRequest(title = "Move me", inlineFileRelativePath = "Inbox.md"))
        service.moveTask(inline.id, "Targets.md", sectionHeader = "## Tasks")
        val targetsText = Files.readString(tempDir.resolve("Targets.md"))
        assertTrue(targetsText.contains("## Tasks Archive\n- [ ] Old"))
        assertTrue(targetsText.contains("## Tasks\n- [ ] Move me"))

        // patchNoteBlock rejects self-merge and task-block merge
        val noteRead = service.noteService.readNote("Targets.md")
        val headingBlk = noteRead.blocks.first()
        val taskBlk = noteRead.blocks.first { it.kind == "task" }
        val selfMerge = kotlin.runCatching {
            service.noteService.patchNoteBlock("Targets.md", headingBlk.stable_id, "merge", secondId = headingBlk.stable_id, expectedDigest = noteRead.content_digest)
        }.exceptionOrNull() as? TaskUtilException
        assertEquals(ErrorCode.USAGE_ERROR, selfMerge?.code)
        val taskMerge = kotlin.runCatching {
            service.noteService.patchNoteBlock("Targets.md", headingBlk.stable_id, "merge", secondId = taskBlk.stable_id, expectedDigest = noteRead.content_digest)
        }.exceptionOrNull() as? TaskUtilException
        assertEquals(ErrorCode.TASK_BLOCK_PROTECTED, taskMerge?.code)

        // Ambiguous bulk prefix fails with AMBIGUOUS_ID
        service.createTask(NewTaskRequest(title = "Second task", explicitId = "dup-1"))
        service.createTask(NewTaskRequest(title = "Third task", explicitId = "dup-2"))
        val amb = kotlin.runCatching {
            service.bulkExecute(ids = listOf("dup-"), query = null, dryRun = true) {
                BulkOutcomeItem(it.id, true)
            }
        }.exceptionOrNull() as? TaskUtilException
        assertEquals(ErrorCode.AMBIGUOUS_ID, amb?.code)
    }
}
