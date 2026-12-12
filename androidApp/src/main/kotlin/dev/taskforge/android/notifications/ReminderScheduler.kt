package dev.taskforge.android.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dev.taskforge.core.model.TaskItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object ReminderScheduler {
    private const val SYNC_WORK_NAME = "taskforge_vault_sync"

    fun scheduleAll(context: Context, tasks: List<TaskItem>, notificationsEnabled: Boolean) {
        if (!notificationsEnabled) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nowMillis = System.currentTimeMillis()

        tasks.filter { !it.status.isTerminal }.forEach { task ->
            val triggerMillis = computeTriggerMillis(task) ?: return@forEach
            if (triggerMillis <= nowMillis) return@forEach

            val intent = Intent(context, ReminderReceiver::class.java).apply {
                putExtra(NotificationHelper.EXTRA_TASK_ID, task.id)
                putExtra(NotificationHelper.EXTRA_TASK_TITLE, task.title)
                putExtra(NotificationHelper.EXTRA_TASK_PROJECT, task.project)
            }
            val pending = PendingIntent.getBroadcast(
                context,
                task.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            scheduleAlarm(alarmManager, triggerMillis, pending)
        }
    }

    fun scheduleSnooze(context: Context, taskId: String, title: String, project: String?, delayMillis: Long = 3_600_000L) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(NotificationHelper.EXTRA_TASK_ID, taskId)
            putExtra(NotificationHelper.EXTRA_TASK_TITLE, title)
            putExtra(NotificationHelper.EXTRA_TASK_PROJECT, project)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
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

    fun computeTriggerMillis(task: TaskItem): Long? {
        val zone = ZoneId.systemDefault()
        val ldt = when {
            !task.reminderAt.isNullOrBlank() -> {
                val norm = task.reminderAt!!.replace(' ', 'T')
                runCatching { LocalDateTime.parse(norm) }.getOrNull()
                    ?: runCatching { LocalDate.parse(norm.take(10)).atTime(9, 0) }.getOrNull()
            }
            !task.dueDate.isNullOrBlank() && !task.dueTime.isNullOrBlank() -> {
                runCatching { LocalDateTime.parse("${task.dueDate}T${task.dueTime}") }.getOrNull()
            }
            !task.dueDate.isNullOrBlank() -> {
                runCatching { LocalDate.parse(task.dueDate).atTime(9, 0) }.getOrNull()
            }
            else -> null
        } ?: return null

        return ldt.atZone(zone).toInstant().toEpochMilli()
    }
}
