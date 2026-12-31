package dev.taskutil.android

import dev.taskutil.android.calendar.CalendarRemoteEvent
import dev.taskutil.android.calendar.CalendarSyncAction
import dev.taskutil.android.calendar.CalendarSyncRecord
import dev.taskutil.android.calendar.CalendarSyncPlanner
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskSource
import dev.taskutil.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarSyncPlannerTest {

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

        val actions = CalendarSyncPlanner.computeActions(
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
    fun `pulls rescheduled date and time from Device calendar back to task`() {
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

        val actions = CalendarSyncPlanner.computeActions(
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

        val updateActions = CalendarSyncPlanner.computeActions(
            tasks = listOf(doneTask),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = false
        )
        assertTrue(updateActions.single() is CalendarSyncAction.UpdateEvent)
        assertEquals("✓ Pay rent", CalendarSyncPlanner.expectedEventTitle(doneTask))

        val deleteActions = CalendarSyncPlanner.computeActions(
            tasks = listOf(doneTask),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = true
        )
        assertTrue(deleteActions.single() is CalendarSyncAction.DeleteEvent)
    }

    @Test
    fun `timed task with null duration does not trigger pull when calendar defaults to 60 minutes`() {
        val task = TaskItem(
            id = "t1",
            stableId = "t-1",
            title = "Standup",
            status = TaskStatus.TODO,
            scheduledDate = "2026-12-15",
            scheduledTime = "09:00",
            durationMinutes = null,
            source = TaskSource.YamlFile("Tasks/Standup.md")
        )
        val records = mapOf(
            "t-1" to CalendarSyncRecord(
                taskKey = "t-1",
                eventId = 401L,
                calendarId = 1L,
                syncedDate = "2026-12-15",
                syncedTime = "09:00",
                syncedDurationMinutes = CalendarSyncPlanner.effectiveDuration("09:00", null),
                syncedTitle = "Standup"
            )
        )
        val remote = mapOf(
            401L to CalendarRemoteEvent(
                eventId = 401L,
                taskKey = "t-1",
                title = "Standup",
                date = "2026-12-15",
                time = "09:00",
                durationMinutes = 60,
                allDay = false
            )
        )

        val actions = CalendarSyncPlanner.computeActions(
            tasks = listOf(task),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = false
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun `simultaneous date changes emit conflict instead of overwriting either side`() {
        val task = TaskItem(
            id = "t1",
            stableId = "t-1",
            title = "Team sync",
            status = TaskStatus.TODO,
            scheduledDate = "2026-12-18",
            scheduledTime = "10:00",
            durationMinutes = 60,
            source = TaskSource.YamlFile("Tasks/Team sync.md")
        )
        val records = mapOf(
            "t-1" to CalendarSyncRecord(
                taskKey = "t-1",
                eventId = 501L,
                calendarId = 1L,
                syncedDate = "2026-12-15",
                syncedTime = "10:00",
                syncedDurationMinutes = 60,
                syncedTitle = "Team sync"
            )
        )
        val remote = mapOf(
            501L to CalendarRemoteEvent(
                eventId = 501L,
                taskKey = "t-1",
                title = "Team sync",
                date = "2026-12-20",
                time = "10:00",
                durationMinutes = 60,
                allDay = false
            )
        )

        val actions = CalendarSyncPlanner.computeActions(
            tasks = listOf(task),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = false
        )
        val conflict = actions.single() as CalendarSyncAction.Conflict
        assertEquals("t-1", conflict.taskKey)
        assertEquals(501L, conflict.eventId)
    }

    @Test
    fun `vault title change and calendar date change emit conflict`() {
        val task = TaskItem(
            id = "t1",
            stableId = "t-1",
            title = "Renamed sync",
            status = TaskStatus.TODO,
            scheduledDate = "2026-12-15",
            scheduledTime = "10:00",
            durationMinutes = 60,
            source = TaskSource.YamlFile("Tasks/Team sync.md")
        )
        val records = mapOf(
            "t-1" to CalendarSyncRecord(
                taskKey = "t-1",
                eventId = 502L,
                calendarId = 1L,
                syncedDate = "2026-12-15",
                syncedTime = "10:00",
                syncedDurationMinutes = 60,
                syncedTitle = "Team sync"
            )
        )
        val remote = mapOf(
            502L to CalendarRemoteEvent(
                eventId = 502L,
                taskKey = "t-1",
                title = "Team sync",
                date = "2026-12-19",
                time = "10:00",
                durationMinutes = 60,
                allDay = false
            )
        )

        val actions = CalendarSyncPlanner.computeActions(
            tasks = listOf(task),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = false
        )
        assertTrue(actions.single() is CalendarSyncAction.Conflict)
    }

    @Test
    fun `identical simultaneous changes converge with no action`() {
        val task = TaskItem(
            id = "t1",
            stableId = "t-1",
            title = "Team sync",
            status = TaskStatus.TODO,
            scheduledDate = "2026-12-20",
            scheduledTime = "11:00",
            durationMinutes = 60,
            source = TaskSource.YamlFile("Tasks/Team sync.md")
        )
        val records = mapOf(
            "t-1" to CalendarSyncRecord(
                taskKey = "t-1",
                eventId = 503L,
                calendarId = 1L,
                syncedDate = "2026-12-15",
                syncedTime = "10:00",
                syncedDurationMinutes = 60,
                syncedTitle = "Team sync"
            )
        )
        val remote = mapOf(
            503L to CalendarRemoteEvent(
                eventId = 503L,
                taskKey = "t-1",
                title = "Team sync",
                date = "2026-12-20",
                time = "11:00",
                durationMinutes = 60,
                allDay = false
            )
        )

        val actions = CalendarSyncPlanner.computeActions(
            tasks = listOf(task),
            existingRecords = records,
            remoteEventsById = remote,
            removeCompleted = false
        )
        assertTrue(actions.isEmpty())
    }
}
