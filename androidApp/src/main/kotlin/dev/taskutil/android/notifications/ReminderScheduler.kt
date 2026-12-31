package dev.taskutil.android.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dev.taskutil.core.model.TaskItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object ReminderScheduler {
    private const val SYNC_WORK_NAME = "taskutil_vault_sync"
    const val TEST_REMINDER_TASK_ID = "__test_reminder__"
    const val DAILY_BRIEFING_REQUEST_CODE = 9001

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun scheduleAll(
        context: Context,
        tasks: List<TaskItem>,
        notificationsEnabled: Boolean,
        recentlyTouchedTaskId: String? = null
    ) {
        if (!notificationsEnabled) {
            cancelAll(context, tasks)
            return
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nowMillis = System.currentTimeMillis()

        tasks.forEach { task ->
            if (task.status.isTerminal) {
                cancelForTask(context, task.id, includeSnooze = true)
                return@forEach
            }
            val triggerMillis = computeTriggerMillis(task)
            if (triggerMillis == null) {
                cancelForTask(context, task.id, includeSnooze = false)
                return@forEach
            }

            val effectiveTrigger = when {
                task.id == recentlyTouchedTaskId && triggerMillis in (nowMillis - 60_000L)..nowMillis -> {
                    nowMillis + 1_000L
                }
                triggerMillis <= nowMillis -> {
                    cancelForTask(context, task.id, includeSnooze = false)
                    return@forEach
                }
                else -> triggerMillis
            }

            val intent = reminderIntent(context, task.id, task.title, task.project)
            val pending = PendingIntent.getBroadcast(
                context,
                task.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            scheduleAlarm(alarmManager, effectiveTrigger, pending)
        }
    }

    fun cancelForTask(context: Context, taskId: String, includeSnooze: Boolean = true) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            reminderIntent(context, taskId),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
        if (includeSnooze) {
            val snoozePending = PendingIntent.getBroadcast(
                context,
                snoozeRequestCode(taskId),
                snoozeIntent(context, taskId),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (snoozePending != null) {
                alarmManager.cancel(snoozePending)
                snoozePending.cancel()
            }
        }
    }

    fun cancelAll(context: Context, tasks: List<TaskItem>) {
        tasks.forEach { cancelForTask(context, it.id, includeSnooze = true) }
    }

    fun scheduleSnooze(
        context: Context,
        taskId: String,
        title: String,
        project: String?,
        delayMillis: Long = 3_600_000L
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = snoozeIntent(context, taskId, title, project)
        val pending = PendingIntent.getBroadcast(
            context,
            snoozeRequestCode(taskId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAlarm(alarmManager, System.currentTimeMillis() + delayMillis, pending)
    }

    fun scheduleDailyBriefing(
        context: Context,
        enabled: Boolean,
        notificationsEnabled: Boolean,
        hour: Int = 8,
        minute: Int = 0,
        now: ZonedDateTime = ZonedDateTime.now()
    ) {
        if (!enabled || !notificationsEnabled) {
            cancelDailyBriefing(context)
            return
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            DAILY_BRIEFING_REQUEST_CODE,
            dailyBriefingIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerMillis = computeNextDailyBriefingMillis(hour, minute, now)
        scheduleAlarm(alarmManager, triggerMillis, pending)
    }

    fun cancelDailyBriefing(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            DAILY_BRIEFING_REQUEST_CODE,
            dailyBriefingIntent(context),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }

    fun computeNextDailyBriefingDateTime(
        hour: Int,
        minute: Int,
        now: LocalDateTime = LocalDateTime.now()
    ): LocalDateTime {
        val clampedHour = hour.coerceIn(0, 23)
        val clampedMinute = minute.coerceIn(0, 59)
        val todayTarget = now.toLocalDate().atTime(clampedHour, clampedMinute)
        return if (todayTarget.isAfter(now)) todayTarget else todayTarget.plusDays(1)
    }

    fun computeNextDailyBriefingMillis(
        hour: Int,
        minute: Int,
        now: ZonedDateTime = ZonedDateTime.now()
    ): Long {
        return computeNextDailyBriefingDateTime(hour, minute, now.toLocalDateTime())
            .atZone(now.zone)
            .toInstant()
            .toEpochMilli()
    }

    fun shouldSendFallbackBriefing(
        now: LocalDateTime,
        hour: Int,
        minute: Int,
        lastSentDate: String?
    ): Boolean {
        val todayStr = now.toLocalDate().toString()
        if (lastSentDate == todayStr) return false
        val targetToday = now.toLocalDate().atTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return !now.isBefore(targetToday) && now.isBefore(targetToday.plusHours(2))
    }

    suspend fun tryClaimFallbackBriefing(
        now: LocalDateTime,
        hour: Int,
        minute: Int,
        claimDate: suspend (String) -> Boolean
    ): Boolean {
        if (!shouldSendFallbackBriefing(now, hour, minute, lastSentDate = null)) return false
        return claimDate(now.toLocalDate().toString())
    }

    fun scheduleTestReminder(context: Context, delayMillis: Long = 5_000L) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = reminderIntent(context, TEST_REMINDER_TASK_ID, "TaskUtil Test Reminder", "TaskUtil")
        val pending = PendingIntent.getBroadcast(
            context,
            TEST_REMINDER_TASK_ID.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAlarm(alarmManager, System.currentTimeMillis() + delayMillis, pending)
    }

    fun ensurePeriodicSync(context: Context) {
        val request = PeriodicWorkRequestBuilder<VaultSyncWorker>(30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun snoozeRequestCode(taskId: String): Int = ("snooze:$taskId").hashCode()

    private fun snoozeIntent(
        context: Context,
        taskId: String,
        title: String? = null,
        project: String? = null
    ): Intent {
        return Intent(context, ReminderReceiver::class.java).apply {
            action = NotificationHelper.ACTION_REMIND
            data = Uri.parse("taskutil://snooze/${Uri.encode(taskId)}")
            putExtra(NotificationHelper.EXTRA_TASK_ID, taskId)
            if (title != null) putExtra(NotificationHelper.EXTRA_TASK_TITLE, title)
            if (project != null) putExtra(NotificationHelper.EXTRA_TASK_PROJECT, project)
        }
    }

    private fun dailyBriefingIntent(context: Context): Intent {
        return Intent(context, ReminderReceiver::class.java).apply {
            action = NotificationHelper.ACTION_DAILY_BRIEFING
            data = Uri.parse("taskutil://daily-briefing")
        }
    }

    private fun reminderIntent(
        context: Context,
        taskId: String,
        title: String? = null,
        project: String? = null
    ): Intent {
        return Intent(context, ReminderReceiver::class.java).apply {
            action = NotificationHelper.ACTION_REMIND
            data = Uri.parse("taskutil://reminder/${Uri.encode(taskId)}")
            putExtra(NotificationHelper.EXTRA_TASK_ID, taskId)
            if (title != null) putExtra(NotificationHelper.EXTRA_TASK_TITLE, title)
            if (project != null) putExtra(NotificationHelper.EXTRA_TASK_PROJECT, project)
        }
    }

    private fun scheduleAlarm(alarmManager: AlarmManager, triggerMillis: Long, pending: PendingIntent) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        if (canExact) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
        }
    }

    fun computeTriggerDateTime(
        task: TaskItem,
        zone: ZoneId = ZoneId.systemDefault()
    ): LocalDateTime? {
        return when {
            !task.reminderAt.isNullOrBlank() -> {
                val norm = task.reminderAt!!.trim().replace(' ', 'T')
                runCatching { OffsetDateTime.parse(norm).atZoneSameInstant(zone).toLocalDateTime() }.getOrNull()
                    ?: runCatching { ZonedDateTime.parse(norm).withZoneSameInstant(zone).toLocalDateTime() }.getOrNull()
                    ?: runCatching { LocalDateTime.parse(norm) }.getOrNull()
                    ?: runCatching { LocalDate.parse(norm.take(10)).atTime(9, 0) }.getOrNull()
            }
            !task.dueDate.isNullOrBlank() && !task.dueTime.isNullOrBlank() -> {
                runCatching {
                    LocalDateTime.of(LocalDate.parse(task.dueDate), LocalTime.parse(task.dueTime))
                }.getOrNull()
            }
            !task.scheduledDate.isNullOrBlank() && !task.scheduledTime.isNullOrBlank() -> {
                runCatching {
                    LocalDateTime.of(LocalDate.parse(task.scheduledDate), LocalTime.parse(task.scheduledTime))
                }.getOrNull()
            }
            !task.dueDate.isNullOrBlank() -> {
                runCatching { LocalDate.parse(task.dueDate).atTime(9, 0) }.getOrNull()
            }
            !task.scheduledDate.isNullOrBlank() -> {
                runCatching { LocalDate.parse(task.scheduledDate).atTime(9, 0) }.getOrNull()
            }
            else -> null
        }
    }

    fun computeTriggerMillis(
        task: TaskItem,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val ldt = computeTriggerDateTime(task, zone) ?: return null
        return ldt.atZone(zone).toInstant().toEpochMilli()
    }
}
