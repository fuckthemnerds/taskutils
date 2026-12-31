package dev.taskutil.android

import dev.taskutil.android.notifications.ReminderScheduler
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskSource
import dev.taskutil.core.model.TaskStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderSchedulerTest {

    private fun task(
        dueDate: String? = null,
        dueTime: String? = null,
        scheduledDate: String? = null,
        scheduledTime: String? = null,
        reminderAt: String? = null
    ) = TaskItem(
        id = "t-1",
        title = "Sample Task",
        status = TaskStatus.TODO,
        dueDate = dueDate,
        dueTime = dueTime,
        scheduledDate = scheduledDate,
        scheduledTime = scheduledTime,
        reminderAt = reminderAt,
        source = TaskSource.YamlFile("taskutil/sample.md")
    )

    @Test
    fun `computeTriggerDateTime handles explicit reminderAt, due, scheduled, and undated`() {
        val zone = ZoneId.of("UTC")

        assertEquals(
            LocalDateTime.of(2026, 12, 25, 14, 30),
            ReminderScheduler.computeTriggerDateTime(task(reminderAt = "2026-12-25T14:30:00Z"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 25, 11, 15),
            ReminderScheduler.computeTriggerDateTime(task(reminderAt = "2026-12-25T11:15"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 25, 9, 0),
            ReminderScheduler.computeTriggerDateTime(task(reminderAt = "2026-12-25"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 26, 16, 45),
            ReminderScheduler.computeTriggerDateTime(task(dueDate = "2026-12-26", dueTime = "16:45"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 27, 8, 15),
            ReminderScheduler.computeTriggerDateTime(task(scheduledDate = "2026-12-27", scheduledTime = "08:15"), zone)
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 28, 9, 0),
            ReminderScheduler.computeTriggerDateTime(task(dueDate = "2026-12-28"), zone)
        )
        assertNull(ReminderScheduler.computeTriggerDateTime(task(), zone))
    }

    @Test
    fun `computeNextDailyBriefingDateTime schedules today if before target and tomorrow otherwise`() {
        val beforeTarget = LocalDateTime.of(2026, 12, 25, 7, 45)
        assertEquals(
            LocalDateTime.of(2026, 12, 25, 8, 0),
            ReminderScheduler.computeNextDailyBriefingDateTime(8, 0, beforeTarget)
        )

        val atTarget = LocalDateTime.of(2026, 12, 25, 8, 0)
        assertEquals(
            LocalDateTime.of(2026, 12, 26, 8, 0),
            ReminderScheduler.computeNextDailyBriefingDateTime(8, 0, atTarget)
        )

        val afterTarget = LocalDateTime.of(2026, 12, 25, 9, 15)
        assertEquals(
            LocalDateTime.of(2026, 12, 26, 8, 0),
            ReminderScheduler.computeNextDailyBriefingDateTime(8, 0, afterTarget)
        )
    }

    @Test
    fun `shouldSendFallbackBriefing respects window and deduplicates per day`() {
        val before = LocalDateTime.of(2026, 12, 25, 7, 59)
        assertFalse(ReminderScheduler.shouldSendFallbackBriefing(before, 8, 0, null))

        val insideWindow = LocalDateTime.of(2026, 12, 25, 8, 45)
        assertTrue(ReminderScheduler.shouldSendFallbackBriefing(insideWindow, 8, 0, null))
        assertTrue(ReminderScheduler.shouldSendFallbackBriefing(insideWindow, 8, 0, "2026-12-24"))
        assertFalse(ReminderScheduler.shouldSendFallbackBriefing(insideWindow, 8, 0, "2026-12-25"))

        val afterWindow = LocalDateTime.of(2026, 12, 25, 10, 0)
        assertFalse(ReminderScheduler.shouldSendFallbackBriefing(afterWindow, 8, 0, null))
    }

    @Test
    fun `tryClaimFallbackBriefing claims only once inside window and skips outside window`() = runBlocking {
        var lastClaimed: String? = null
        var claimCalls = 0
        val claim: suspend (String) -> Boolean = { date ->
            claimCalls++
            if (lastClaimed == date) false
            else {
                lastClaimed = date
                true
            }
        }

        val before = LocalDateTime.of(2026, 12, 25, 7, 59)
        assertFalse(ReminderScheduler.tryClaimFallbackBriefing(before, 8, 0, claim))
        assertEquals(0, claimCalls)

        val inside = LocalDateTime.of(2026, 12, 25, 8, 30)
        assertTrue(ReminderScheduler.tryClaimFallbackBriefing(inside, 8, 0, claim))
        assertFalse(ReminderScheduler.tryClaimFallbackBriefing(inside.plusMinutes(30), 8, 0, claim))
        assertEquals(2, claimCalls)
        assertEquals("2026-12-25", lastClaimed)
    }
}
