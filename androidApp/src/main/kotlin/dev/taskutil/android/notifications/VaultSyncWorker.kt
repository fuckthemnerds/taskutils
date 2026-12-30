package dev.taskutil.android.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.taskutil.android.calendar.CalendarSyncManager
import dev.taskutil.android.storage.AndroidVaultStorageFactory
import dev.taskutil.android.storage.VaultPreferences
import dev.taskutil.android.widget.TaskUtilWidgetProvider
import dev.taskutil.core.model.SmartView
import dev.taskutil.core.model.TaskFilter
import dev.taskutil.core.service.TaskQueryEngine
import dev.taskutil.core.service.VaultTaskService
import java.time.LocalDate
import java.time.LocalDateTime

class VaultSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefsStore = VaultPreferences(applicationContext)
        val prefs = prefsStore.getSnapshot()
        val storage = AndroidVaultStorageFactory.create(applicationContext, prefs) ?: return Result.success()

        val service = VaultTaskService(storage)
        var snapshot = runCatching { service.refresh() }.getOrElse { return Result.retry() }

        if (prefs.calendarSyncEnabled &&
            prefs.selectedCalendarId != null &&
            CalendarSyncManager.hasCalendarPermissions(applicationContext)
        ) {
            val report = CalendarSyncManager.syncWithVault(
                context = applicationContext,
                tasks = snapshot.tasks,
                calendarId = prefs.selectedCalendarId,
                removeCompleted = prefs.removeCompletedFromCalendar,
                service = service
            )
            if (report.pulledToVault > 0) {
                snapshot = runCatching { service.refresh() }.getOrElse { snapshot }
            }
        }

        ReminderScheduler.scheduleAll(applicationContext, snapshot.tasks, prefs.notificationsEnabled)
        ReminderScheduler.scheduleDailyBriefing(
            context = applicationContext,
            enabled = prefs.dailyBriefingEnabled,
            notificationsEnabled = prefs.notificationsEnabled,
            hour = prefs.dailyBriefingHour,
            minute = prefs.dailyBriefingMinute
        )
        TaskUtilWidgetProvider.refreshAllWidgets(applicationContext)

        if (prefs.notificationsEnabled && prefs.dailyBriefingEnabled) {
            val now = LocalDateTime.now()
            if (ReminderScheduler.shouldSendFallbackBriefing(
                    now = now,
                    hour = prefs.dailyBriefingHour,
                    minute = prefs.dailyBriefingMinute,
                    lastSentDate = prefs.lastDailyBriefingDate
                )
            ) {
                val todayCount = TaskQueryEngine.filterAndSort(snapshot.tasks, TaskFilter(smartView = SmartView.TODAY)).size
                val overdueCount = TaskQueryEngine.filterAndSort(snapshot.tasks, TaskFilter(smartView = SmartView.OVERDUE)).size
                NotificationHelper.showDailyBriefing(applicationContext, todayCount, overdueCount)
                prefsStore.setLastDailyBriefingDate(LocalDate.now().toString())
            }
        }

        return Result.success()
    }
}
