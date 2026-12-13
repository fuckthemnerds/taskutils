package dev.taskforge.android.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.taskforge.android.storage.VaultPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(NotificationHelper.EXTRA_TASK_ID) ?: return
        val title = intent.getStringExtra(NotificationHelper.EXTRA_TASK_TITLE) ?: "Obsidian Task"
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
