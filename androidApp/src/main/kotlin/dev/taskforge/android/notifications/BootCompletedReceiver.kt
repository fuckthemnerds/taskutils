package dev.taskforge.android.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.taskforge.android.storage.AndroidVaultStorageFactory
import dev.taskforge.android.storage.VaultPreferences
import dev.taskforge.android.widget.TaskForgeWidgetProvider
import dev.taskforge.core.service.VaultTaskService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val allowed = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
        if (intent.action !in allowed) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = VaultPreferences(context).getSnapshot()
                val storage = AndroidVaultStorageFactory.create(context, prefs) ?: return@launch
                val service = VaultTaskService(storage)
                val snapshot = runCatching { service.refresh() }.getOrNull() ?: return@launch

                ReminderScheduler.scheduleAll(context, snapshot.tasks, prefs.notificationsEnabled)
                ReminderScheduler.ensurePeriodicSync(context)
                TaskForgeWidgetProvider.refreshAllWidgets(context)

                if (prefs.notificationsEnabled && intent.action == Intent.ACTION_BOOT_COMPLETED) {
                    val now = System.currentTimeMillis()
                    val windowStart = now - 24L * 3_600_000L
                    val missed = snapshot.tasks.filter { task ->
                        !task.status.isTerminal &&
                            ReminderScheduler.computeTriggerMillis(task)?.let { it in windowStart until now } == true
                    }.map { it.title }
                    if (missed.isNotEmpty()) {
                        NotificationHelper.showMissedRemindersSummary(context, missed)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
