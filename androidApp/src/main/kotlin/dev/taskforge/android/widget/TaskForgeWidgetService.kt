package dev.taskforge.android.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import dev.taskforge.android.R
import dev.taskforge.android.storage.AndroidVaultStorageFactory
import dev.taskforge.android.storage.VaultPreferences
import dev.taskforge.core.config.SpaceEvaluator
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.service.VaultTaskService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class TaskForgeWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        return TaskForgeRemoteViewsFactory(applicationContext, widgetId)
    }
}

private class TaskForgeRemoteViewsFactory(
    private val context: Context,
    private val widgetId: Int
) : RemoteViewsService.RemoteViewsFactory {
    private var tasks: List<TaskItem> = emptyList()

    override fun onCreate() {}

    override fun onDataSetChanged() {
        tasks = runBlocking(Dispatchers.IO) {
            val prefsStore = VaultPreferences(context)
            val prefs = prefsStore.getSnapshot()
            val storage = AndroidVaultStorageFactory.create(context, prefs) ?: return@runBlocking emptyList()
            val service = VaultTaskService(storage)
            val snap = runCatching { service.refresh() }.getOrNull() ?: return@runBlocking emptyList()
            val slug = prefsStore.getWidgetSpaceSlug(widgetId)

            when {
                slug.startsWith("project:") -> {
                    val proj = slug.removePrefix("project:")
                    snap.tasks.filter { t ->
                        !t.status.isTerminal && t.effectiveProjects.any { it.equals(proj, ignoreCase = true) }
                    }
                }
                slug == "__all__" -> snap.tasks.filter { !tIsDone(it) }
                else -> {
                    val space = snap.spaces.firstOrNull { it.slug == slug || it.id == slug }
                    if (space != null) {
                        SpaceEvaluator.evaluate(space, snap.tasks)
                    } else {
                        snap.tasks.filter { !it.status.isTerminal }
                    }
                }
            }.take(40)
        }
    }

    private fun tIsDone(t: TaskItem) = t.status.isTerminal

    override fun onDestroy() {
        tasks = emptyList()
    }

    override fun getCount(): Int = tasks.size

    override fun getViewAt(position: Int): RemoteViews {
        val task = tasks.getOrNull(position) ?: return RemoteViews(context.packageName, R.layout.widget_task_item)
        val views = RemoteViews(context.packageName, R.layout.widget_task_item)
        views.setTextViewText(R.id.widget_item_title, task.title)

        val meta = listOfNotNull(
            task.dueDate?.let { d -> if (task.dueTime != null) "$d ${task.dueTime}" else d },
            task.project?.let { "[[$it]]" }
        ).joinToString(" • ")
        views.setTextViewText(R.id.widget_item_meta, meta)

        val toggleFill = Intent().apply {
            putExtra(TaskForgeWidgetProvider.EXTRA_WIDGET_CLICK_TYPE, "toggle")
            putExtra(TaskForgeWidgetProvider.EXTRA_TASK_ID, task.stableId ?: task.id)
        }
        views.setOnClickFillInIntent(R.id.widget_item_checkbox, toggleFill)

        val openFill = Intent().apply {
            putExtra(TaskForgeWidgetProvider.EXTRA_WIDGET_CLICK_TYPE, "open")
            putExtra(TaskForgeWidgetProvider.EXTRA_TASK_ID, task.stableId ?: task.id)
        }
        views.setOnClickFillInIntent(R.id.widget_item_body, openFill)

        return views
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = tasks.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()
    override fun hasStableIds(): Boolean = true
}
