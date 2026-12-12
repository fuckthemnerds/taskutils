package dev.taskforge.android.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.taskforge.android.calendar.GoogleCalendarSyncManager
import dev.taskforge.android.storage.AndroidVaultStorageFactory
import dev.taskforge.android.storage.VaultPreferences
import dev.taskforge.android.widget.TaskForgeWidgetProvider
import dev.taskforge.core.model.SmartView
import dev.taskforge.core.model.TaskFilter
import dev.taskforge.core.service.TaskQueryEngine
import dev.taskforge.core.service.VaultTaskService
import java.time.LocalTime

class VaultSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = VaultPreferences(applicationContext).getSnapshot()
        val storage = AndroidVaultStorageFactory.create(applicationContext, prefs) ?: return Result.success()

        val service = VaultTaskService(storage)
        var snapshot = runCatching { service.refresh() }.getOrElse { return Result.retry() }

        if (prefs.googleCalendarSyncEnabled &&
            prefs.selectedGoogleCalendarId != null &&
            GoogleCalendarSyncManager.hasCalendarPermissions(applicationContext)
        ) {
            val report = GoogleCalendarSyncManager.syncWithVault(
                context = applicationContext,
                tasks = snapshot.tasks,
                calendarId = prefs.selectedGoogleCalendarId,
                removeCompleted = prefs.removeCompletedFromCalendar,
                service = service
            )
            if (report.pulledToVault > 0) {
                snapshot = runCatching { service.refresh() }.getOrElse { snapshot }
            }
        }

        ReminderScheduler.scheduleAll(applicationContext, snapshot.tasks, prefs.notificationsEnabled)
        TaskForgeWidgetProvider.refreshAllWidgets(applicationContext)

        if (prefs.notificationsEnabled && prefs.dailyBriefingEnabled) {
            val now = LocalTime.now()
            if (now.hour == prefs.dailyBriefingHour && now.minute < 35) {
                val todayCount = TaskQueryEngine.filterAndSort(snapshot.tasks, TaskFilter(smartView = SmartView.TODAY)).size
                val overdueCount = TaskQueryEngine.filterAndSort(snapshot.tasks, TaskFilter(smartView = SmartView.OVERDUE)).size
                NotificationHelper.showDailyBriefing(applicationContext, todayCount, overdueCount)
            }
        }

        return Result.success()
    }
}
