package dev.taskforge.android.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(NotificationHelper.EXTRA_TASK_ID) ?: return
        val title = intent.getStringExtra(NotificationHelper.EXTRA_TASK_TITLE) ?: "Obsidian Task"
        val project = intent.getStringExtra(NotificationHelper.EXTRA_TASK_PROJECT)
        NotificationHelper.showTaskReminder(context, taskId, title, project)
    }
}
