package dev.taskutil.core.parser

import dev.taskutil.core.config.VaultDialect
import dev.taskutil.core.model.InlineFormatStyle
import dev.taskutil.core.model.NewTaskRequest
import dev.taskutil.core.model.RecurrenceFrequency
import dev.taskutil.core.model.RecurrenceRule
import dev.taskutil.core.model.TaskMutation
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskStatus
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YamlAndInlineCodecTest {

    @Test
    fun `round-trips real Legacy YAML preserving gcal keys and logbook`() {
        val original = """
            ---
            type: task
            id: t-mw4x80qslrnt
            title: Ewolucja - Konst. Księstwa Warszawskiego
            status: todo
            due: 2026-11-13
            project: "[[Uniwersytet]]"
            parent: "[[Rok Akademicki]]"
            created: 2026-11-06T12:58:31
            gcal_event_id: 20sk2pi31hs995h60run2j25ac
            gcal_calendar_id: cc2540ef@group.calendar.google.com
            ---

            ###### Legacy Details-Logbuch

            > [!log] 2026-09-27 21:28:07
            > 25.01.2027 r. – 07.02.2027 r
        """.trimIndent() + "\n"

        val parsed = YamlTaskCodec.parseTask("Legacy/Items/Ewolucja.md", original)
        assertNotNull(parsed)
        assertEquals("t-mw4x80qslrnt", parsed.id)
        assertEquals("Uniwersytet", parsed.project)
        assertEquals("Rok Akademicki", parsed.parent)
        assertEquals("2026-11-13", parsed.dueDate)
        assertEquals(TaskStatus.TODO, parsed.status)

        val mutated = YamlTaskCodec.applyMutation(
            existingContent = original,
            mutation = TaskMutation(
                status = TaskStatus.DONE,
                appendLogEntry = "Reviewed chapter 3"
            ),
            now = LocalDateTime.of(2026, 12, 11, 22, 0, 0),
            dialect = VaultDialect.legacyPreset()
        )

        assertTrue(mutated.contains("status: done"))
        assertTrue(mutated.contains("completed: 2026-12-11T22:00:00"))
        assertTrue(mutated.contains("gcal_event_id: 20sk2pi31hs995h60run2j25ac"))
        assertTrue(mutated.contains("gcal_calendar_id: cc2540ef@group.calendar.google.com"))
        assertTrue(mutated.contains("> [!log] 2026-09-27 21:28:07"))
        assertTrue(mutated.contains("> [!log] 2026-12-11 22:00:00"))
        assertTrue(mutated.contains("> Reviewed chapter 3"))
    }

    @Test
    fun `parses Legacy project and area with hex color`() {
        val area = """
            ---
            type: area
            id: p-muck2s6g57qz
            status: active
            color: "#a855f7"
            created: 2026-09-22
            ---
        """.trimIndent()

        val project = YamlTaskCodec.parseProject("Legacy/Projects/Uniwersytet.md", area)
        assertNotNull(project)
        assertEquals("Uniwersytet", project.name)
        assertEquals("p-muck2s6g57qz", project.id)
        assertEquals("#a855f7", project.colorHex)
    }

    @Test
    fun `parses and updates inline emoji and bracket tasks surgically`() {
        val md = """
            # Notes
            - [ ] Read constitution ⏫ 📅 2026-12-15 #studia [[Uniwersytet]]
            - [ ] Giihih [created:: 2026-08-10] [due:: 2026-12-20] [priority:: high]
        """.trimIndent() + "\n"

        val tasks = InlineTaskCodec.parseFile("Notes/Test.md", md)
        assertEquals(2, tasks.size)

        val emojiTask = tasks[0]
        assertEquals("Read constitution", emojiTask.title)
        assertEquals(TaskPriority.HIGH, emojiTask.priority)
        assertEquals("2026-12-15", emojiTask.dueDate)
        assertEquals(listOf("studia"), emojiTask.tags)
        assertEquals("Uniwersytet", emojiTask.project)
        assertEquals(InlineFormatStyle.EMOJI, (emojiTask.source as dev.taskutil.core.model.TaskSource.InlineLine).formatStyle)

        val mutatedEmoji = InlineTaskCodec.applyMutation(
            emojiTask,
            TaskMutation(removeTags = listOf("studia"), clearProject = true),
            LocalDate.of(2026, 12, 11)
        )
        assertFalse(mutatedEmoji.contains("#studia"))
        assertFalse(mutatedEmoji.contains("[[Uniwersytet]]"))
        assertTrue(mutatedEmoji.contains("📅 2026-12-15"))
        assertTrue(mutatedEmoji.contains("⏫"))

        val dvTask = tasks[1]
        assertEquals("Giihih", dvTask.title)
        assertEquals("2026-08-10", dvTask.createdAt)
        assertEquals("2026-12-20", dvTask.dueDate)
        assertEquals(TaskPriority.HIGH, dvTask.priority)

        val updatedLine = InlineTaskCodec.applyMutation(
            dvTask,
            TaskMutation(status = TaskStatus.DONE),
            LocalDate.of(2026, 12, 11)
        )
        assertTrue(updatedLine.startsWith("- [x] Giihih"))
        assertTrue(updatedLine.contains("[completion:: 2026-12-11]"))
        assertFalse(updatedLine.contains("✅"))
    }

    @Test
    fun `quick capture parser extracts due, scheduled, reminder, priority, tags, project, recurrence`() {
        val today = LocalDate.of(2026, 12, 11)
        val req = QuickCaptureParser.parse(
            "Submit essay !urgent @tomorrow ~+3d ^2026-12-12T09:00 #uni [[Uniwersytet]] every 2 weeks",
            today = today
        )
        assertEquals("Submit essay", req.title)
        assertEquals(TaskPriority.URGENT, req.priority)
        assertEquals("2026-12-12", req.dueDate)
        assertEquals("2026-12-14", req.scheduledDate)
        assertEquals("2026-12-12T09:00", req.reminderAt)
        assertEquals(listOf("uni"), req.tags)
        assertEquals("Uniwersytet", req.project)
        assertEquals(RecurrenceRule(RecurrenceFrequency.WEEKLY, 2), req.recurrence)
    }

    @Test
    fun `create new YAML task defaults to YamlNotes task-file format and ignores non-task notes with status`() {
        val (id, content) = YamlTaskCodec.createNewTaskContent(
            NewTaskRequest(
                title = "Buy coffee",
                dueDate = "2026-12-12",
                project = "Miscellaneous",
                priority = TaskPriority.MEDIUM,
                description = "Single origin beans"
            ),
            now = LocalDateTime.of(2026, 12, 11, 22, 30, 0)
        )
        assertTrue(id.startsWith("t-"))
        assertTrue(content.contains("status: open"))
        assertTrue(content.contains("projects: [\"[[Miscellaneous]]\"]"))
        assertTrue(content.contains("dateCreated: 2026-12-11T22:30:00"))
        assertTrue(content.contains("Single origin beans"))
        assertFalse(content.contains("type: task"))

        val reparsed = YamlTaskCodec.parseTask("taskutil/Buy coffee.md", content)
        assertNotNull(reparsed)
        assertEquals("Buy coffee", reparsed.title)
        assertEquals("Miscellaneous", reparsed.project)
        assertEquals(TaskPriority.MEDIUM, reparsed.priority)
        assertEquals("Single origin beans", reparsed.description)
        assertNull(reparsed.completedAt)

        // Clippings note with status: inbox outside Tasks/ must NOT be misparsed as a TaskNote
        val clipping = """
            ---
            title: "Some article"
            status: inbox
            ---
            Body text
        """.trimIndent()
        assertNull(YamlTaskCodec.parseTask("Clippings/Article.md", clipping))
    }

    @Test
    fun `inline codec defaults to Bracket format on create and mutation`() {
        val line = InlineTaskCodec.formatNewLine(
            NewTaskRequest(
                title = "Write tests",
                dueDate = "2026-12-15",
                priority = TaskPriority.HIGH,
                project = "TaskUtil"
            ),
            today = LocalDate.of(2026, 12, 11)
        )
        assertTrue(line.contains("[priority:: high]"))
        assertTrue(line.contains("[due:: 2026-12-15]"))
        assertTrue(line.contains("[created:: 2026-12-11]"))
        assertTrue(line.contains("[id:: "))
        assertFalse(line.contains("📅"))
        assertFalse(line.contains("⏫"))
    }

    @Test
    fun `quick capture parses natural time ranges, standalone times, durations, and preserves hyphenated titles`() {
        val today = LocalDate.of(2026, 12, 12)

        val rangeReq = QuickCaptureParser.parse("Team sync @tomorrow 2-4pm [[Work]]", today)
        assertEquals("Team sync", rangeReq.title)
        assertEquals("2026-12-13", rangeReq.dueDate)
        assertEquals("14:00", rangeReq.dueTime)
        assertEquals(120, rangeReq.durationMinutes)
        assertEquals("Work", rangeReq.project)

        val durReq = QuickCaptureParser.parse("Deep work 14:00 90m ~today", today)
        assertEquals("Deep work", durReq.title)
        assertEquals("2026-12-12", durReq.scheduledDate)
        assertEquals("14:00", durReq.scheduledTime)
        assertEquals(90, durReq.durationMinutes)

        val noonReq = QuickCaptureParser.parse("Lunch at noon", today)
        assertEquals("Lunch", noonReq.title)
        assertEquals("2026-12-12", noonReq.dueDate)
        assertEquals("12:00", noonReq.dueTime)

        val hyphenReq = QuickCaptureParser.parse("Read IBM 1-7 notes", today)
        assertEquals("Read IBM 1-7 notes", hyphenReq.title)
        assertNull(hyphenReq.dueTime)
        assertNull(hyphenReq.durationMinutes)
    }

    @Test
    fun `quick capture parses natural reminder tokens`() {
        val today = LocalDate.of(2026, 12, 13)

        val tomTimed = QuickCaptureParser.parse("Call bank ^tomorrowT09:00", today)
        assertEquals("Call bank", tomTimed.title)
        assertEquals("2026-12-14T09:00", tomTimed.reminderAt)

        val todayOnly = QuickCaptureParser.parse("Check mail ^today", today)
        assertEquals("Check mail", todayOnly.title)
        assertEquals("2026-12-13T09:00", todayOnly.reminderAt)

        val timeOnly = QuickCaptureParser.parse("Take meds ^18:30", today)
        assertEquals("Take meds", timeOnly.title)
        assertEquals("2026-12-13T18:30", timeOnly.reminderAt)

        val timeWithDue = QuickCaptureParser.parse("Submit paper @tomorrow ^18:30", today)
        assertEquals("Submit paper", timeWithDue.title)
        assertEquals("2026-12-14", timeWithDue.dueDate)
        assertEquals("2026-12-14T18:30", timeWithDue.reminderAt)

        val isoExact = QuickCaptureParser.parse("Meeting ^2026-12-20T14:15", today)
        assertEquals("Meeting", isoExact.title)
        assertEquals("2026-12-20T14:15", isoExact.reminderAt)
    }

    @Test
    fun `frontmatter preserves quoted commas in inline lists and escapes newlines in scalars`() {
        val doc = FrontmatterDocument.empty()
        doc.setInlineList("projects", listOf("[[Law, Vol 1]]", "[[Other]]"))
        doc.setScalar("note", FrontmatterDocument.formatScalarIfNeeded("line1\nstatus: done"))
        val rendered = doc.render()

        val reparsed = FrontmatterDocument.parse(rendered)
        assertEquals(listOf("[[Law, Vol 1]]", "[[Other]]"), reparsed.getList("projects"))
        assertEquals("line1\nstatus: done", reparsed.getScalar("note"))
        assertNull(reparsed.getScalar("status"))
    }
}
