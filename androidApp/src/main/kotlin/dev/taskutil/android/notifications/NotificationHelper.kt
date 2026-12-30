package dev.taskutil.android.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.taskutil.android.MainActivity

object NotificationHelper {
    const val CHANNEL_REMINDERS = "task_reminders"
    const val CHANNEL_BRIEFING = "daily_briefing"

    const val ACTION_REMIND = "dev.taskutil.android.ACTION_TASK_REMINDER"
    const val ACTION_DAILY_BRIEFING = "dev.taskutil.android.ACTION_DAILY_BRIEFING"
    const val ACTION_COMPLETE = "dev.taskutil.android.ACTION_COMPLETE_TASK"
    const val ACTION_SNOOZE = "dev.taskutil.android.ACTION_SNOOZE_TASK"
    const val EXTRA_TASK_ID = "extra_task_id"
    const val EXTRA_TASK_TITLE = "extra_task_title"
    const val EXTRA_TASK_PROJECT = "extra_task_project"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Task Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Due and scheduled task reminders"
        }

        val briefingChannel = NotificationChannel(
            CHANNEL_BRIEFING,
            "Daily Briefing",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Morning summary of today's and overdue tasks"
        }

        manager.createNotificationChannel(reminderChannel)
        manager.createNotificationChannel(briefingChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun showTaskReminder(
        context: Context,
        taskId: String,
        title: String,
        project: String?
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val notifId = taskId.hashCode()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (taskId != ReminderScheduler.TEST_REMINDER_TASK_ID) {
                data = Uri.parse("taskutil://task/${Uri.encode(taskId)}")
            }
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val completeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_COMPLETE
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_NOTIFICATION_ID, notifId)
        }
        val completePending = PendingIntent.getBroadcast(
            context,
            notifId + 1,
            completeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snooze10Intent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TASK_TITLE, title)
            putExtra(EXTRA_TASK_PROJECT, project)
            putExtra(EXTRA_NOTIFICATION_ID, notifId)
            putExtra(EXTRA_SNOOZE_MINUTES, 10)
        }
        val snooze10Pending = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            snooze10Intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snooze30Intent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TASK_TITLE, title)
            putExtra(EXTRA_TASK_PROJECT, project)
            putExtra(EXTRA_NOTIFICATION_ID, notifId)
            putExtra(EXTRA_SNOOZE_MINUTES, 30)
        }
        val snooze30Pending = PendingIntent.getBroadcast(
            context,
            notifId + 3,
            snooze30Intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val subtitle = project?.let { "[[$it]]" } ?: "Task"
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(dev.taskutil.android.R.drawable.ic_notification_reminder)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, "Complete", completePending)
            .addAction(0, "Snooze 10m", snooze10Pending)
            .addAction(0, "Snooze 30m", snooze30Pending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    @SuppressLint("MissingPermission")
    fun showDailyBriefing(
        context: Context,
        todayCount: Int,
        overdueCount: Int,
        allowEmpty: Boolean = false
    ) {
        if (!hasNotificationPermission(context)) return
        if (!allowEmpty && todayCount == 0 && overdueCount == 0) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            data = Uri.parse("taskutil://today")
        }
        val openPending = PendingIntent.getActivity(
            context,
            9001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = if (todayCount == 0 && overdueCount == 0) {
            "No tasks due or overdue today"
        } else {
            buildString {
                append("$todayCount due/scheduled today")
                if (overdueCount > 0) append(" • $overdueCount overdue")
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_BRIEFING)
            .setSmallIcon(dev.taskutil.android.R.drawable.ic_notification_reminder)
            .setContentTitle("TaskUtil Daily Briefing")
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(9001, notification)
        }
    }

    @SuppressLint("MissingPermission")
    fun showMissedRemindersSummary(
        context: Context,
        missedTitles: List<String>
    ) {
        if (!hasNotificationPermission(context) || missedTitles.isEmpty()) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            9002,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(dev.taskutil.android.R.drawable.ic_notification_reminder)
            .setContentTitle("Missed Reminders (${missedTitles.size})")
            .setContentText(missedTitles.take(3).joinToString(" • "))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(9002, notification)
        }
    }
}
