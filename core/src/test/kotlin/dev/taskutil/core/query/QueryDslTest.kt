package dev.taskutil.core.query

import dev.taskutil.core.model.ErrorCode
import dev.taskutil.core.model.TaskUtilException
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskSource
import dev.taskutil.core.model.TaskStatus
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class QueryDslTest {

    private val today = LocalDate.of(2026, 12, 11)

    private val sampleTasks = listOf(
        TaskItem(
            id = "t-1",
            stableId = "s-1",
            title = "Write quarterly report",
            status = TaskStatus.IN_PROGRESS,
            priority = TaskPriority.HIGH,
            dueDate = "2026-12-13",
            projects = listOf("Łódź Launch"),
            contexts = listOf("office"),
            tags = listOf("work/reports"),
            props = mapOf(
                "effort" to JsonPrimitive(4),
                "due date" to JsonPrimitive("next week"),
                "platforms" to JsonArray(listOf(JsonPrimitive("android"), JsonPrimitive("linux")))
            ),
            source = TaskSource.YamlFile("Tasks/Report.md")
        ),
        TaskItem(
            id = "t-2",
            stableId = "s-2",
            title = "Deploy server",
            status = TaskStatus.TODO,
            priority = TaskPriority.HIGHEST,
            dueDate = "2026-12-25",
            dependsOn = listOf("s-1"),
            tags = listOf("ops"),
            source = TaskSource.InlineLine("Notes/Ops.md", 10, "- [ ] Deploy server", indentSpaces = 0)
        ),
        TaskItem(
            id = "t-3",
            stableId = "s-3",
            title = "Verify metrics",
            status = TaskStatus.DONE,
            priority = TaskPriority.LOW,
            parent = "Write quarterly report",
            parentId = "s-1",
            source = TaskSource.InlineLine("Tasks/Report.md", 12, "  - [x] Verify metrics", indentSpaces = 2)
        )
    )

    @Test
    fun `evaluates boolean logic, date ranges, accent folding, hierarchy, dependencies, and typed props`() {
        assertEquals(listOf("t-1"), QueryEvaluator.filter(sampleTasks, "status:open due:<next7d", today).map { it.id })
        assertEquals(listOf("t-1"), QueryEvaluator.filter(sampleTasks, "project:~lodz tag:work", today).map { it.id })
        assertEquals(listOf("t-1"), QueryEvaluator.filter(sampleTasks, "prop:effort>=3 prop:platforms=any(android,ios)", today).map { it.id })
        assertEquals(listOf("t-1"), QueryEvaluator.filter(sampleTasks, "prop:\"due date\"=\"next week\"", today).map { it.id })
        assertEquals(listOf("t-2"), QueryEvaluator.filter(sampleTasks, "blocked:true priority:>=high", today).map { it.id })
        assertEquals(listOf("t-1"), QueryEvaluator.filter(sampleTasks, "blocking:true has-subtasks:true", today).map { it.id })
        assertEquals(listOf("t-3"), QueryEvaluator.filter(sampleTasks, "subtask:true parent-open:true", today).map { it.id })
        assertEquals(listOf("t-1", "t-2"), QueryEvaluator.filter(sampleTasks, "status:open AND (context:office OR source:inline)", today).map { it.id })
        assertEquals(listOf("t-2"), QueryEvaluator.filter(sampleTasks, "status:open NOT context:office", today).map { it.id })
    }

    @Test
    fun `rejects bare words, slash in file, and unsupported note- or event- tokens with exact error codes`() {
        val bare = assertFailsWith<TaskUtilException> { QueryParser.parse("milk") }
        assertEquals(ErrorCode.INVALID_QUERY, bare.code)

        val slashFile = assertFailsWith<TaskUtilException> { QueryParser.parse("file:Notes/Ops") }
        assertEquals(ErrorCode.INVALID_QUERY, slashFile.code)

        val eventTok = assertFailsWith<TaskUtilException> { QueryParser.parse("event-rsvp:declined") }
        assertEquals(ErrorCode.USAGE_ERROR, eventTok.code)
    }
}
