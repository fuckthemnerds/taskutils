package dev.taskforge.android

import dev.taskforge.android.calendar.CalendarRemoteEvent
import dev.taskforge.android.calendar.CalendarSyncAction
import dev.taskforge.android.calendar.CalendarSyncRecord
import dev.taskforge.android.calendar.GoogleCalendarSyncPlanner
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.model.TaskSource
import dev.taskforge.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleCalendarSyncPlannerTest {

    @Test
    fun `inserts new dated task and deletes cancelled or removed tasks`() {
        val t1 = TaskItem(
            id = "t1",
            stableId = "t-1",
            title = "Write report",
            status = TaskStatus.TODO,
            dueDate = "2026-12-15",
            dueTime = "14:00",
            durationMinutes = 90,
            source = TaskSource.YamlFile("Tasks/Write report.md")
        )
        val t2 = TaskItem(
            id = "t2",
            stableId = "t-2",
            title = "Cancelled item",
            status = TaskStatus.CANCELLED,
            dueDate = "2026-12-16",
            source = TaskSource.YamlFile("Tasks/Cancelled.md")
        )

        val records = mapOf(
            "t-2" to CalendarSyncRecord(
                taskKey = "t-2",
                eventId = 200L,
                calendarId = 1L,
                syncedDate = "2026-12-16",
                syncedTitle = "Cancelled item"
            )
        )
        val remote = mapOf(
            200L to CalendarRemoteEvent(
                eventId = 200L,
                taskKey = "t-2",
                title = "Cancelled item",
                date = "2026-12-16",
                time = null,
                durationMinutes = null,
                allDay = true
            )
        )

        val actions = GoogleCalendarSyncPlanner.computeActions(
            tasks = listOf(t1, t2),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = false
        )

        val insert = actions.filterIsInstance<CalendarSyncAction.InsertEvent>().single()
        assertEquals("t-1", insert.taskKey)
        assertEquals("2026-12-15", insert.date)
        assertEquals("14:00", insert.time)
        assertEquals(90, insert.durationMinutes)

        val delete = actions.filterIsInstance<CalendarSyncAction.DeleteEvent>().single()
        assertEquals(200L, delete.eventId)
    }

    @Test
    fun `pulls rescheduled date and time from Google Calendar back to task`() {
        val task = TaskItem(
            id = "t1",
            stableId = "t-1",
            title = "Team sync",
            status = TaskStatus.TODO,
            scheduledDate = "2026-12-15",
            scheduledTime = "10:00",
            durationMinutes = 60,
            source = TaskSource.YamlFile("Tasks/Team sync.md")
        )
        val records = mapOf(
            "t-1" to CalendarSyncRecord(
                taskKey = "t-1",
                eventId = 101L,
                calendarId = 1L,
                syncedDate = "2026-12-15",
                syncedTime = "10:00",
                syncedDurationMinutes = 60,
                syncedTitle = "Team sync"
            )
        )
        val remote = mapOf(
            101L to CalendarRemoteEvent(
                eventId = 101L,
                taskKey = "t-1",
                title = "Team sync",
                date = "2026-12-17",
                time = "15:30",
                durationMinutes = 45,
                allDay = false
            )
        )

        val actions = GoogleCalendarSyncPlanner.computeActions(
            tasks = listOf(task),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = false
        )

        val pull = actions.filterIsInstance<CalendarSyncAction.PullFromCalendarToTask>().single()
        assertEquals("2026-12-17", pull.newDate)
        assertEquals("15:30", pull.newTime)
        assertEquals(45, pull.newDurationMinutes)
        assertTrue(pull.usesScheduledField)
    }

    @Test
    fun `completed task updates title with checkmark or deletes when removeCompleted is true`() {
        val doneTask = TaskItem(
            id = "t1",
            stableId = "t-1",
            title = "Pay rent",
            status = TaskStatus.DONE,
            dueDate = "2026-12-15",
            source = TaskSource.YamlFile("Tasks/Pay rent.md")
        )
        val records = mapOf(
            "t-1" to CalendarSyncRecord(
                taskKey = "t-1",
                eventId = 301L,
                calendarId = 1L,
                syncedDate = "2026-12-15",
                syncedTitle = "Pay rent"
            )
        )
        val remote = mapOf(
            301L to CalendarRemoteEvent(
                eventId = 301L,
                taskKey = "t-1",
                title = "Pay rent",
                date = "2026-12-15",
                time = null,
                durationMinutes = null,
                allDay = true
            )
        )

        val updateActions = GoogleCalendarSyncPlanner.computeActions(
            tasks = listOf(doneTask),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = false
        )
        assertTrue(updateActions.single() is CalendarSyncAction.UpdateEvent)
        assertEquals("✓ Pay rent", GoogleCalendarSyncPlanner.expectedEventTitle(doneTask))

        val deleteActions = GoogleCalendarSyncPlanner.computeActions(
            tasks = listOf(doneTask),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = true
        )
        assertTrue(deleteActions.single() is CalendarSyncAction.DeleteEvent)
    }
}
