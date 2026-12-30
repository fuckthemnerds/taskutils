package dev.taskutil.android.storage

import android.content.Context
import dev.taskutil.android.calendar.CalendarSyncManager
import dev.taskutil.android.notifications.ReminderScheduler
import dev.taskutil.android.widget.TaskUtilWidgetProvider
import dev.taskutil.core.service.VaultSnapshot
import dev.taskutil.core.service.VaultTaskService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AndroidVaultSyncHelper {
    fun computeStorageSignature(prefs: AppPreferencesState): String {
        return "${prefs.vaultTreeUri}|${prefs.vaultDirectPath}|${prefs.preferDirectFileAccess}|${AndroidVaultStorageFactory.hasAllFilesAccess()}"
    }

    suspend fun syncAfterBackgroundChange(
        context: Context,
        prefs: AppPreferencesState,
        service: VaultTaskService,
        initialSnapshot: VaultSnapshot,
        recentlyTouchedTaskId: String? = null
    ): VaultSnapshot = withContext(Dispatchers.IO) {
        var snap = initialSnapshot
        if (prefs.calendarSyncEnabled &&
            prefs.selectedCalendarId != null &&
            CalendarSyncManager.hasCalendarPermissions(context)
        ) {
            val report = CalendarSyncManager.syncWithVault(
                context = context,
                tasks = snap.tasks,
                calendarId = prefs.selectedCalendarId,
                removeCompleted = prefs.removeCompletedFromCalendar,
                service = service
            )
            if (report.pulledToVault > 0) {
                snap = runCatching { service.refresh() }.getOrElse { snap }
            }
        }
        VaultSnapshotCache.save(context, computeStorageSignature(prefs), snap)
        ReminderScheduler.scheduleAll(context, snap.tasks, prefs.notificationsEnabled, recentlyTouchedTaskId)
        TaskUtilWidgetProvider.refreshAllWidgets(context)
        snap
    }
}
