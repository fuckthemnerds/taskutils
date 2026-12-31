package dev.taskutil.core.service

import dev.taskutil.core.model.CalendarDayAgenda
import dev.taskutil.core.model.KanbanColumn
import dev.taskutil.core.model.KanbanGroupBy
import dev.taskutil.core.model.ProjectItem
import dev.taskutil.core.model.SmartView
import dev.taskutil.core.model.TaskFilter
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskStatus
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
data class MetadataBucket(
    val name: String,
    val openCount: Int,
    val completedCount: Int,
    val overdueCount: Int,
    val colorHex: String? = null,
    val icon: String? = null
)

object TaskQueryEngine {

    fun filterAndSort(
        tasks: List<TaskItem>,
        filter: TaskFilter,
        today: LocalDate = LocalDate.now()
    ): List<TaskItem> {
        val todayStr = today.toString()
        val upcomingEndStr = today.plusDays(7).toString()

        return tasks.filter { task ->
            if (!filter.includeCompleted && task.status.isTerminal) return@filter false
            if (filter.status != null && task.status != filter.status) return@filter false
            if (!filter.project.isNullOrBlank() && task.effectiveProjects.none { it.equals(filter.project, ignoreCase = true) }) {
                return@filter false
            }
            if (!filter.tag.isNullOrBlank() && task.tags.none { it.equals(filter.tag.removePrefix("#"), ignoreCase = true) }) {
                return@filter false
            }
            if (!filter.parent.isNullOrBlank() && !task.parent.equals(filter.parent, ignoreCase = true)) {
                return@filter false
            }
            if (!filter.searchQuery.isNullOrBlank()) {
                val q = filter.searchQuery.trim()
                val matches = task.title.contains(q, ignoreCase = true) ||
                    (task.description?.contains(q, ignoreCase = true) == true) ||
                    (task.project?.contains(q, ignoreCase = true) == true) ||
                    task.tags.any { it.contains(q, ignoreCase = true) }
                if (!matches) return@filter false
            }

            when (filter.smartView) {
                SmartView.TODAY -> {
                    !task.status.isTerminal && (
                        (task.dueDate != null && task.dueDate <= todayStr) ||
                            (task.scheduledDate != null && task.scheduledDate <= todayStr)
                        )
                }
                SmartView.OVERDUE -> {
                    !task.status.isTerminal && task.dueDate != null && task.dueDate < todayStr
                }
                SmartView.UPCOMING -> {
                    !task.status.isTerminal && (
                        (task.dueDate != null && task.dueDate in todayStr..upcomingEndStr) ||
                            (task.scheduledDate != null && task.scheduledDate in todayStr..upcomingEndStr)
                        )
                }
                SmartView.INBOX -> {
                    !task.status.isTerminal &&
                        task.project.isNullOrBlank() &&
                        task.dueDate == null &&
                        task.scheduledDate == null
                }
                SmartView.ALL -> true
            }
        }.sortedWith(defaultComparator(todayStr))
    }

    fun buildKanban(
        tasks: List<TaskItem>,
        projects: List<ProjectItem>,
        groupBy: KanbanGroupBy,
        projectFilter: String? = null,
        includeCompleted: Boolean = true,
        today: LocalDate = LocalDate.now()
    ): List<KanbanColumn> {
        val filtered = filterAndSort(
            tasks = tasks,
            filter = TaskFilter(
                smartView = SmartView.ALL,
                project = projectFilter,
                includeCompleted = includeCompleted
            ),
            today = today
        )

        return when (groupBy) {
            KanbanGroupBy.STATUS -> {
                val visibleStatuses = TaskStatus.entries.filter {
                    it == TaskStatus.TODO || it == TaskStatus.IN_PROGRESS || it == TaskStatus.PLANNED ||
                        it == TaskStatus.ON_HOLD || it == TaskStatus.DONE || it == TaskStatus.CANCELLED ||
                        filtered.any { t -> t.status == it }
                }
                visibleStatuses.map { status ->
                    KanbanColumn(
                        key = status.yamlValue,
                        title = status.displayName,
                        tasks = filtered.filter { it.status == status }
                    )
                }
            }
            KanbanGroupBy.PROJECT -> {
                val projectColors = projects.associate { it.name.lowercase() to it.colorHex }
                val knownNames = projects.map { it.name }.toMutableList()
                filtered.mapNotNull { it.project }.forEach { proj ->
                    if (knownNames.none { it.equals(proj, ignoreCase = true) }) {
                        knownNames.add(proj)
                    }
                }
                val columns = knownNames.map { name ->
                    KanbanColumn(
                        key = name,
                        title = name,
                        colorHex = projectColors[name.lowercase()],
                        tasks = filtered.filter { it.effectiveProjects.any { p -> p.equals(name, ignoreCase = true) } }
                    )
                }.toMutableList()
                val noProjectTasks = filtered.filter { it.effectiveProjects.isEmpty() }
                if (noProjectTasks.isNotEmpty() || columns.isEmpty()) {
                    columns.add(
                        0,
                        KanbanColumn(
                            key = "__inbox__",
                            title = "No Project",
                            tasks = noProjectTasks
                        )
                    )
                }
                columns
            }
            KanbanGroupBy.PRIORITY -> {
                listOf(
                    TaskPriority.HIGHEST,
                    TaskPriority.HIGH,
                    TaskPriority.MEDIUM,
                    TaskPriority.NONE,
                    TaskPriority.LOW,
                    TaskPriority.LOWEST
                ).map { prio ->
                    KanbanColumn(
                        key = prio.yamlValue,
                        title = prio.displayName,
                        tasks = filtered.filter { it.priority == prio }
                    )
                }
            }
            KanbanGroupBy.TAG -> {
                val distinctTags = filtered.flatMap { it.tags }.distinct().sortedBy { it.lowercase() }
                val columns = distinctTags.map { tag ->
                    KanbanColumn(
                        key = tag,
                        title = "#$tag",
                        tasks = filtered.filter { t -> t.tags.any { it.equals(tag, ignoreCase = true) } }
                    )
                }.toMutableList()
                val untagged = filtered.filter { it.tags.isEmpty() }
                if (untagged.isNotEmpty() || columns.isEmpty()) {
                    columns.add(
                        0,
                        KanbanColumn(
                            key = "__untagged__",
                            title = "No Tags",
                            tasks = untagged
                        )
                    )
                }
                columns
            }
            KanbanGroupBy.DUE_DATE -> {
                val todayStr = today.toString()
                val tomorrowStr = today.plusDays(1).toString()
                val next7Str = today.plusDays(7).toString()
                listOf(
                    KanbanColumn(
                        key = "__overdue__",
                        title = "Overdue",
                        tasks = filtered.filter { !it.status.isTerminal && it.dueDate != null && it.dueDate < todayStr }
                    ),
                    KanbanColumn(
                        key = "__today__",
                        title = "Today",
                        tasks = filtered.filter { it.dueDate == todayStr }
                    ),
                    KanbanColumn(
                        key = "__tomorrow__",
                        title = "Tomorrow",
                        tasks = filtered.filter { it.dueDate == tomorrowStr }
                    ),
                    KanbanColumn(
                        key = "__next7d__",
                        title = "Next 7 Days",
                        tasks = filtered.filter { it.dueDate != null && it.dueDate > tomorrowStr && it.dueDate <= next7Str }
                    ),
                    KanbanColumn(
                        key = "__later__",
                        title = "Later",
                        tasks = filtered.filter { it.dueDate != null && it.dueDate > next7Str }
                    ),
                    KanbanColumn(
                        key = "__nodate__",
                        title = "No Due Date",
                        tasks = filtered.filter { it.dueDate == null }
                    )
                )
            }
        }
    }

    fun summarizeProjects(
        tasks: List<TaskItem>,
        projects: List<ProjectItem>,
        today: LocalDate = LocalDate.now()
    ): List<MetadataBucket> {
        val todayStr = today.toString()
        val colorMap = projects.associate { it.name.lowercase() to it.colorHex }
        val iconMap = projects.associate { it.name.lowercase() to it.icon }
        val names = projects.map { it.name }.toMutableList()
        tasks.flatMap { it.effectiveProjects }.forEach { proj ->
            if (names.none { it.equals(proj, ignoreCase = true) }) {
                names.add(proj)
            }
        }
        return names.map { name ->
            val matching = tasks.filter { t -> t.effectiveProjects.any { it.equals(name, ignoreCase = true) } }
            val open = matching.count { !it.status.isTerminal }
            val completed = matching.count { it.status.isTerminal }
            val overdue = matching.count { !it.status.isTerminal && it.dueDate != null && it.dueDate < todayStr }
            MetadataBucket(
                name = name,
                openCount = open,
                completedCount = completed,
                overdueCount = overdue,
                colorHex = colorMap[name.lowercase()],
                icon = iconMap[name.lowercase()]
            )
        }.sortedWith(compareByDescending<MetadataBucket> { it.openCount }.thenBy { it.name.lowercase() })
    }

    fun summarizeTags(
        tasks: List<TaskItem>,
        today: LocalDate = LocalDate.now()
    ): List<MetadataBucket> = summarizeTokens(tasks, today) { it.tags }

    fun summarizeContexts(
        tasks: List<TaskItem>,
        today: LocalDate = LocalDate.now()
    ): List<MetadataBucket> = summarizeTokens(tasks, today) { it.contexts }

    private fun summarizeTokens(
        tasks: List<TaskItem>,
        today: LocalDate,
        selector: (TaskItem) -> List<String>
    ): List<MetadataBucket> {
        val todayStr = today.toString()
        val displayNames = linkedMapOf<String, String>()
        val counts = linkedMapOf<String, IntArray>() // [open, completed, overdue]
        for (task in tasks) {
            val isTerminal = task.status.isTerminal
            val isOverdue = !isTerminal && task.dueDate != null && task.dueDate < todayStr
            val seenInTask = HashSet<String>()
            for (raw in selector(task)) {
                val key = raw.lowercase()
                if (!seenInTask.add(key)) continue
                displayNames.putIfAbsent(key, raw)
                val arr = counts.getOrPut(key) { IntArray(3) }
                if (isTerminal) {
                    arr[1]++
                } else {
                    arr[0]++
                    if (isOverdue) arr[2]++
                }
            }
        }
        return counts.entries.map { (key, arr) ->
            MetadataBucket(
                name = displayNames.getValue(key),
                openCount = arr[0],
                completedCount = arr[1],
                overdueCount = arr[2]
            )
        }.sortedWith(compareByDescending<MetadataBucket> { it.openCount }.thenBy { it.name.lowercase() })
    }

    fun buildCalendarAgenda(
        tasks: List<TaskItem>,
        startDate: LocalDate,
        endDate: LocalDate
    ): List<CalendarDayAgenda> {
        val result = mutableListOf<CalendarDayAgenda>()
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            val dateStr = cursor.toString()
            val dayTasks = tasks.filter { task ->
                task.dueDate == dateStr || task.scheduledDate == dateStr
            }.sortedWith(defaultComparator(dateStr))
            result.add(CalendarDayAgenda(date = dateStr, tasks = dayTasks))
            cursor = cursor.plusDays(1)
        }
        return result
    }

    fun defaultComparator(todayStr: String = LocalDate.now().toString()): Comparator<TaskItem> {
        return Comparator { a, b ->
            // Open tasks before terminal tasks
            val terminalCmp = a.status.isTerminal.compareTo(b.status.isTerminal)
            if (terminalCmp != 0) return@Comparator terminalCmp

            // Overdue tasks first among open tasks
            val aOverdue = !a.status.isTerminal && a.dueDate != null && a.dueDate < todayStr
            val bOverdue = !b.status.isTerminal && b.dueDate != null && b.dueDate < todayStr
            val overdueCmp = bOverdue.compareTo(aOverdue)
            if (overdueCmp != 0) return@Comparator overdueCmp

            // Earlier effective date first (nulls last)
            val aDate = a.dueDate ?: a.scheduledDate ?: "9999-12-31"
            val bDate = b.dueDate ?: b.scheduledDate ?: "9999-12-31"
            val dateCmp = aDate.compareTo(bDate)
            if (dateCmp != 0) return@Comparator dateCmp

            // Higher priority first
            val prioCmp = b.priority.sortRank.compareTo(a.priority.sortRank)
            if (prioCmp != 0) return@Comparator prioCmp

            a.title.lowercase().compareTo(b.title.lowercase())
        }
    }
}
