package dev.taskutil.android.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.taskutil.android.storage.AndroidVaultStorageFactory
import dev.taskutil.android.storage.VaultPreferences
import dev.taskutil.core.model.SmartView
import dev.taskutil.core.model.TaskFilter
import dev.taskutil.core.service.TaskQueryEngine
import dev.taskutil.core.service.VaultTaskService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == NotificationHelper.ACTION_DAILY_BRIEFING) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val prefsStore = VaultPreferences(context)
                    val prefs = prefsStore.getSnapshot()
                    if (prefs.notificationsEnabled && prefs.dailyBriefingEnabled) {
                        ReminderScheduler.scheduleDailyBriefing(
                            context = context,
                            enabled = true,
                            notificationsEnabled = true,
                            hour = prefs.dailyBriefingHour,
                            minute = prefs.dailyBriefingMinute,
                            now = ZonedDateTime.now().plusMinutes(1)
                        )
                        val todayStr = LocalDate.now().toString()
                        if (prefs.lastDailyBriefingDate != todayStr) {
                            val storage = AndroidVaultStorageFactory.create(context, prefs)
                            if (storage != null) {
                                val service = VaultTaskService(storage)
                                val snapshot = runCatching { service.refresh() }.getOrNull()
                                if (snapshot != null) {
                                    val todayCount = TaskQueryEngine.filterAndSort(
                                        snapshot.tasks,
                                        TaskFilter(smartView = SmartView.TODAY)
                                    ).size
                                    val overdueCount = TaskQueryEngine.filterAndSort(
                                        snapshot.tasks,
                                        TaskFilter(smartView = SmartView.OVERDUE)
                                    ).size
                                    NotificationHelper.showDailyBriefing(context, todayCount, overdueCount)
                                    prefsStore.setLastDailyBriefingDate(todayStr)
                                }
                            }
                        }
                    } else {
                        ReminderScheduler.cancelDailyBriefing(context)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val taskId = intent.getStringExtra(NotificationHelper.EXTRA_TASK_ID) ?: return
        val title = intent.getStringExtra(NotificationHelper.EXTRA_TASK_TITLE) ?: "Task"
        val project = intent.getStringExtra(NotificationHelper.EXTRA_TASK_PROJECT)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = VaultPreferences(context).getSnapshot()
                if (taskId == ReminderScheduler.TEST_REMINDER_TASK_ID || prefs.notificationsEnabled) {
                    NotificationHelper.showTaskReminder(context, taskId, title, project)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
