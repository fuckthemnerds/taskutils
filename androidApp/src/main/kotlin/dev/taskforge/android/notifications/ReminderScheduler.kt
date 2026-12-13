package dev.taskforge.android.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dev.taskforge.core.model.TaskItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object ReminderScheduler {
    private const val SYNC_WORK_NAME = "taskforge_vault_sync"
    const val TEST_REMINDER_TASK_ID = "__test_reminder__"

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
                cancelForTask(context, task.id)
                return@forEach
            }
            val triggerMillis = computeTriggerMillis(task)
            if (triggerMillis == null) {
                cancelForTask(context, task.id)
                return@forEach
            }

            val effectiveTrigger = when {
                task.id == recentlyTouchedTaskId && triggerMillis in (nowMillis - 60_000L)..nowMillis -> {
                    nowMillis + 1_000L
                }
                triggerMillis <= nowMillis -> {
                    cancelForTask(context, task.id)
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

    fun cancelForTask(context: Context, taskId: String) {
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
    }

    fun cancelAll(context: Context, tasks: List<TaskItem>) {
        tasks.forEach { cancelForTask(context, it.id) }
    }

    fun scheduleSnooze(
        context: Context,
        taskId: String,
        title: String,
        project: String?,
        delayMillis: Long = 3_600_000L
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = reminderIntent(context, taskId, title, project)
        val pending = PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAlarm(alarmManager, System.currentTimeMillis() + delayMillis, pending)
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

    private fun reminderIntent(
        context: Context,
        taskId: String,
        title: String? = null,
        project: String? = null
    ): Intent {
        return Intent(context, ReminderReceiver::class.java).apply {
            action = NotificationHelper.ACTION_REMIND
            data = Uri.parse("taskforge://reminder/${Uri.encode(taskId)}")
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
