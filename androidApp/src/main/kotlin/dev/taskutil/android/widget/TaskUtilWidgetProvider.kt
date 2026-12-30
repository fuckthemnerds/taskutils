package dev.taskutil.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import dev.taskutil.android.MainActivity
import dev.taskutil.android.R
import dev.taskutil.android.ShareReceiverActivity
import dev.taskutil.android.storage.AndroidVaultStorageFactory
import dev.taskutil.android.storage.AndroidVaultSyncHelper
import dev.taskutil.android.storage.VaultPreferences
import dev.taskutil.core.service.VaultTaskService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TaskUtilWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = VaultPreferences(context)
                for (widgetId in appWidgetIds) {
                    val slug = prefs.getWidgetSpaceSlug(widgetId)
                    withContext(Dispatchers.Main) {
                        updateWidget(context, appWidgetManager, widgetId, slug)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = VaultPreferences(context)
        CoroutineScope(Dispatchers.IO).launch {
            for (id in appWidgetIds) {
                prefs.removeWidgetConfig(id)
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_REFRESH -> {
                refreshAllWidgets(context)
            }
            ACTION_WIDGET_ITEM_CLICK -> {
                val clickType = intent.getStringExtra(EXTRA_WIDGET_CLICK_TYPE) ?: "open"
                val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return
                if (clickType == "toggle") {
                    val pendingResult = goAsync()
                    CoroutineScope(Dispatchers.IO).launch {
                        try {
                            val prefs = VaultPreferences(context).getSnapshot()
                            val storage = AndroidVaultStorageFactory.create(context, prefs)
                            if (storage != null) {
                                val service = VaultTaskService(storage)
                                runCatching { service.completeTask(taskId) }
                                val snap = service.getSnapshot()
                                AndroidVaultSyncHelper.syncAfterBackgroundChange(context, prefs, service, snap)
                            } else {
                                refreshAllWidgets(context)
                            }
                        } finally {
                            pendingResult.finish()
                        }
                    }
                } else {
                    val openIntent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("taskutil:///task/${Uri.encode(taskId)}"),
                        context,
                        MainActivity::class.java
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(openIntent)
                }
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_REFRESH = "dev.taskutil.android.widget.ACTION_REFRESH"
        const val ACTION_WIDGET_ITEM_CLICK = "dev.taskutil.android.widget.ACTION_ITEM_CLICK"
        const val EXTRA_WIDGET_CLICK_TYPE = "extra_widget_click_type"
        const val EXTRA_TASK_ID = "extra_widget_task_id"

        fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, widgetId: Int, slug: String) {
            val title = when {
                slug.startsWith("project:") -> slug.removePrefix("project:")
                slug == "__all__" -> "All Tasks"
                else -> slug.replace('-', ' ').replaceFirstChar { it.uppercase() }
            }

            val views = RemoteViews(context.packageName, R.layout.widget_task_list)
            views.setTextViewText(R.id.widget_title, title)

            val serviceIntent = Intent(context, TaskUtilWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_task_list, serviceIntent)
            views.setEmptyView(R.id.widget_task_list, R.id.widget_empty_view)

            val headerTarget = if (slug.startsWith("project:")) {
                "taskutil:///project/${Uri.encode(slug.removePrefix("project:"))}"
            } else if (slug == "__all__") {
                "taskutil:///search"
            } else {
                "taskutil:///space/$slug"
            }
            val headerPending = PendingIntent.getActivity(
                context,
                widgetId * 10 + 1,
                Intent(Intent.ACTION_VIEW, Uri.parse(headerTarget), context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_title, headerPending)

            val addPending = PendingIntent.getActivity(
                context,
                widgetId * 10 + 2,
                Intent(context, ShareReceiverActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_add_btn, addPending)

            val refreshPending = PendingIntent.getBroadcast(
                context,
                widgetId * 10 + 3,
                Intent(context, TaskUtilWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_REFRESH
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

            val itemTemplatePending = PendingIntent.getBroadcast(
                context,
                widgetId * 10 + 4,
                Intent(context, TaskUtilWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_ITEM_CLICK
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            views.setPendingIntentTemplate(R.id.widget_task_list, itemTemplatePending)

            appWidgetManager.updateAppWidget(widgetId, views)
        }

        fun refreshAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TaskUtilWidgetProvider::class.java))
            if (ids.isEmpty()) return
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_task_list)
            CoroutineScope(Dispatchers.IO).launch {
                val prefs = VaultPreferences(context)
                for (id in ids) {
                    val slug = prefs.getWidgetSpaceSlug(id)
                    withContext(Dispatchers.Main) {
                        updateWidget(context, manager, id, slug)
                    }
                }
            }
        }
    }
}
