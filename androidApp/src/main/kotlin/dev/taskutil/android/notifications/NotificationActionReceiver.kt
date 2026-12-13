package dev.taskutil.android.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import dev.taskutil.android.calendar.CalendarSyncManager
import dev.taskutil.android.storage.AndroidVaultStorageFactory
import dev.taskutil.android.storage.VaultPreferences
import dev.taskutil.android.widget.TaskUtilWidgetProvider
import dev.taskutil.core.service.VaultTaskService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(NotificationHelper.EXTRA_NOTIFICATION_ID, 0)
        val taskId = intent.getStringExtra(NotificationHelper.EXTRA_TASK_ID) ?: return

        when (intent.action) {
            NotificationHelper.ACTION_SNOOZE -> {
                val title = intent.getStringExtra(NotificationHelper.EXTRA_TASK_TITLE) ?: "Task"
                val project = intent.getStringExtra(NotificationHelper.EXTRA_TASK_PROJECT)
                val minutes = intent.getIntExtra(NotificationHelper.EXTRA_SNOOZE_MINUTES, 10)
                ReminderScheduler.scheduleSnooze(context, taskId, title, project, minutes * 60_000L)
                NotificationManagerCompat.from(context).cancel(notifId)
            }
            NotificationHelper.ACTION_COMPLETE -> {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val prefs = VaultPreferences(context).getSnapshot()
                        val storage = AndroidVaultStorageFactory.create(context, prefs)
                        if (storage != null) {
                            val service = VaultTaskService(storage)
                            runCatching { service.completeTask(taskId) }
                            val snap = runCatching { service.refresh() }.getOrNull()
                            if (snap != null &&
                                prefs.calendarSyncEnabled &&
                                prefs.selectedCalendarId != null &&
                                CalendarSyncManager.hasCalendarPermissions(context)
                            ) {
                                CalendarSyncManager.syncWithVault(
                                    context = context,
                                    tasks = snap.tasks,
                                    calendarId = prefs.selectedCalendarId,
                                    removeCompleted = prefs.removeCompletedFromCalendar,
                                    service = service
                                )
                            }
                            TaskUtilWidgetProvider.refreshAllWidgets(context)
                        }
                        NotificationManagerCompat.from(context).cancel(notifId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
