package dev.taskutil.core.config

import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Serializable
data class TaskSectionGroup(
    val key: String,
    val title: String,
    val tasks: List<TaskItem>
)

@Serializable
data class FilterCondition(
    val id: String = "",
    val type: String,
    val operator: String,
    val value: String? = null,
    val days: Int? = null,
    val propertyName: String? = null,
    val useInCalendarView: Boolean = true,
    val useInDistributionView: Boolean = false
)

@Serializable
data class FilterGroup(
    val id: String = "",
    val conditions: List<FilterCondition> = emptyList(),
    val matchMode: String = "all"
)

@Serializable
data class FilterGroupSet(
    val filterGroups: List<FilterGroup> = emptyList(),
    val filterGroupsMatchMode: String = "all"
)

@Serializable
data class SortCriterion(
    val field: String,
    val ascending: Boolean = true
)

@Serializable
data class QuickFilterGroup(
    val id: String,
    val name: String,
    val colorIndex: Int = 0,
    val filterGroup: FilterGroup
)

@Serializable
data class SpaceSection(
    val id: String = "primary",
    val kind: String = "taskQuery",
    val query: FilterGroupSet = FilterGroupSet(),
    val sortCriteria: List<SortCriterion> = emptyList(),
    val groupBy: String = "none",
    val kanbanMode: Boolean = false,
    val showAllKanbanColumns: Boolean = false,
    val groupSortAscending: Boolean? = null,
    val columnOrder: List<String> = emptyList()
)

@Serializable
data class SpaceDefinition(
    val id: String,
    val slug: String,
    val schemaVersion: Int = 2,
    val name: String,
    val displayOrder: Int = 0,
    val hidden: Boolean = false,
    val icon: String = "list",
    val color: Long? = null,
    val modifiedAt: Long? = null,
    val defaultTags: List<String> = emptyList(),
    val defaultDueDateType: String = "none",
    val defaultScheduledDateType: String = "none",
    val defaultStartDateType: String = "none",
    val useDailyNoteAsDefault: Boolean = false,
    val widgetUsesGrouping: Boolean = true,
    val useGlobalDisplaySettings: Boolean = true,
    val defaultListVersion: Int = 2,
    val defaultContexts: List<String> = emptyList(),
    val defaultProjects: List<String> = emptyList(),
    val inheritStorageSettings: Boolean = true,
    val defaultAdditionalProperties: Map<String, JsonElement> = emptyMap(),
    val quickFilterGroups: List<QuickFilterGroup> = emptyList(),
    val sections: List<SpaceSection> = emptyList()
) {
    val primaryTaskSection: SpaceSection?
        get() = sections.firstOrNull { it.kind == "taskQuery" } ?: sections.firstOrNull()
}

@Serializable
data class SpaceDeletionRecord(
    val id: String,
    val slug: String? = null,
    val deletedAt: Long
)

@Serializable
data class SpaceValidationIssue(
    val path: String,
    val message: String
)

object SpaceValidator {
    fun validate(space: SpaceDefinition): List<SpaceValidationIssue> {
        val issues = mutableListOf<SpaceValidationIssue>()
        if (space.id.isBlank()) issues.add(SpaceValidationIssue("$.id", "Space id must not be blank"))
        if (space.slug.isBlank()) issues.add(SpaceValidationIssue("$.slug", "Space slug must not be blank"))
        if (space.name.isBlank()) issues.add(SpaceValidationIssue("$.name", "Space name must not be blank"))
        space.sections.forEachIndexed { sIdx, sec ->
            if (sec.kind !in setOf("taskQuery", "eventQuery", "noteQuery")) {
                issues.add(SpaceValidationIssue("$.sections[$sIdx].kind", "Unsupported section kind: ${sec.kind}"))
            }
            if (sec.query.filterGroupsMatchMode !in setOf("all", "any")) {
                issues.add(SpaceValidationIssue("$.sections[$sIdx].query.filterGroupsMatchMode", "Must be 'all' or 'any'"))
            }
            sec.query.filterGroups.forEachIndexed { gIdx, grp ->
                if (grp.matchMode !in setOf("all", "any")) {
                    issues.add(SpaceValidationIssue("$.sections[$sIdx].query.filterGroups[$gIdx].matchMode", "Must be 'all' or 'any'"))
                }
            }
        }
        return issues
    }
}

object SpaceEvaluator {
    fun evaluate(
        space: SpaceDefinition,
        tasks: List<TaskItem>,
        activeQuickFilterIds: Set<String> = emptySet(),
        today: LocalDate = LocalDate.now()
    ): List<TaskItem> {
        val primary = space.primaryTaskSection
        val base = if (primary == null) {
            tasks
        } else {
            tasks.filter { task -> matchesGroupSet(task, primary.query, today) }
        }

        val quickFiltered = if (activeQuickFilterIds.isEmpty()) {
            base
        } else {
            val activeGroups = space.quickFilterGroups.filter { it.id in activeQuickFilterIds }
            base.filter { task ->
                activeGroups.all { qf -> matchesGroup(task, qf.filterGroup, today) }
            }
        }

        val criteria = primary?.sortCriteria.orEmpty()
        return if (criteria.isEmpty()) {
            quickFiltered
        } else {
            quickFiltered.sortedWith(buildComparator(criteria))
        }
    }

    fun groupTasks(
        tasks: List<TaskItem>,
        groupBy: String,
        today: LocalDate = LocalDate.now(),
        ascending: Boolean? = null
    ): List<TaskSectionGroup> {
        val norm = groupBy.trim().lowercase()
        if (norm.isEmpty() || norm == "none") {
            return if (tasks.isEmpty()) emptyList() else listOf(TaskSectionGroup("__flat__", "Tasks", tasks))
        }
        val todayStr = today.toString()
        val tomorrowStr = today.plusDays(1).toString()

        return when (norm) {
            "happensdate", "duedate", "due", "scheduleddate", "scheduled", "cancelleddate" -> {
                fun dateFor(t: TaskItem): String? = when (norm) {
                    "duedate", "due" -> t.dueDate
                    "scheduleddate", "scheduled" -> t.scheduledDate
                    "cancelleddate" -> t.cancelledAt?.take(10)
                    else -> t.happensDate
                }
                val buckets = linkedMapOf<String, Pair<String, MutableList<TaskItem>>>()
                for (task in tasks) {
                    val d = dateFor(task)
                    val (key, title) = when {
                        d == null -> "zzzz_nodate" to "No Date"
                        !task.status.isTerminal && d < todayStr -> "0000_overdue" to "Overdue"
                        d == todayStr -> "0001_today" to "Today"
                        d == tomorrowStr -> "0002_tomorrow" to "Tomorrow"
                        else -> {
                            val parsed = runCatching { LocalDate.parse(d) }.getOrNull()
                            val dayLabel = parsed?.dayOfWeek?.getDisplayName(TextStyle.SHORT, Locale.getDefault()) ?: ""
                            d to if (dayLabel.isNotEmpty()) "$d ($dayLabel)" else d
                        }
                    }
                    buckets.getOrPut(key) { title to mutableListOf() }.second.add(task)
                }
                val sortedKeys = if (ascending == false) buckets.keys.sortedDescending() else buckets.keys.sorted()
                sortedKeys.map { k ->
                    val pair = buckets[k]!!
                    TaskSectionGroup(key = k, title = pair.first, tasks = pair.second)
                }
            }
            "status" -> {
                TaskStatus.entries.mapNotNull { st ->
                    val matching = tasks.filter { it.status == st }
                    if (matching.isEmpty()) null else TaskSectionGroup(st.yamlValue, st.displayName, matching)
                }
            }
            "priority" -> {
                listOf(
                    TaskPriority.HIGHEST,
                    TaskPriority.HIGH,
                    TaskPriority.MEDIUM,
                    TaskPriority.NONE,
                    TaskPriority.LOW,
                    TaskPriority.LOWEST
                ).mapNotNull { pr ->
                    val matching = tasks.filter { it.priority == pr }
                    if (matching.isEmpty()) null else TaskSectionGroup(pr.yamlValue, pr.displayName, matching)
                }
            }
            "project" -> {
                val map = linkedMapOf<String, MutableList<TaskItem>>()
                for (t in tasks) {
                    val proj = t.effectiveProjects.firstOrNull() ?: "No Project"
                    map.getOrPut(proj) { mutableListOf() }.add(t)
                }
                map.entries.sortedBy { if (it.key == "No Project") "zzz" else it.key.lowercase() }
                    .map { TaskSectionGroup(it.key, it.key, it.value) }
            }
            "tag" -> {
                val map = linkedMapOf<String, MutableList<TaskItem>>()
                for (t in tasks) {
                    val tag = t.tags.firstOrNull()?.let { "#$it" } ?: "No Tags"
                    map.getOrPut(tag) { mutableListOf() }.add(t)
                }
                map.entries.sortedBy { if (it.key == "No Tags") "zzz" else it.key.lowercase() }
                    .map { TaskSectionGroup(it.key, it.key, it.value) }
            }
            "file" -> {
                tasks.groupBy { it.source.relativePath }
                    .entries.sortedBy { it.key.lowercase() }
                    .map { TaskSectionGroup(it.key, it.key.substringAfterLast('/'), it.value) }
            }
            else -> if (tasks.isEmpty()) emptyList() else listOf(TaskSectionGroup("__flat__", "Tasks", tasks))
        }
    }

    fun matchesGroupSet(task: TaskItem, set: FilterGroupSet, today: LocalDate): Boolean {
        if (set.filterGroups.isEmpty()) return true
        return if (set.filterGroupsMatchMode.equals("any", ignoreCase = true)) {
            set.filterGroups.any { matchesGroup(task, it, today) }
        } else {
            set.filterGroups.all { matchesGroup(task, it, today) }
        }
    }

    fun matchesGroup(task: TaskItem, group: FilterGroup, today: LocalDate): Boolean {
        if (group.conditions.isEmpty()) return true
        return if (group.matchMode.equals("any", ignoreCase = true)) {
            group.conditions.any { matchesCondition(task, it, today) }
        } else {
            group.conditions.all { matchesCondition(task, it, today) }
        }
    }

    private fun matchesCondition(task: TaskItem, cond: FilterCondition, today: LocalDate): Boolean {
        val op = cond.operator.lowercase()
        val valStr = cond.value
        return when (cond.type.lowercase()) {
            "status" -> {
                val target = TaskStatus.fromAny(valStr)
                when (op) {
                    "equals" -> task.status == target
                    "not_equals" -> task.status != target
                    else -> true
                }
            }
            "priority" -> {
                val target = TaskPriority.fromString(valStr)
                when (op) {
                    "equals" -> task.priority == target
                    "not_equals" -> task.priority != target
                    else -> true
                }
            }
            "due_date" -> matchDate(task.dueDate, op, cond.days, valStr, today)
            "scheduled_date" -> matchDate(task.scheduledDate, op, cond.days, valStr, today)
            "start_date" -> matchDate(task.startDate, op, cond.days, valStr, today)
            "completion_date" -> matchDate(task.completedAt?.take(10), op, cond.days, valStr, today)
            "cancelled_date" -> matchDate(task.cancelledAt?.take(10), op, cond.days, valStr, today)
            "created_date" -> matchDate(task.createdAt?.take(10), op, cond.days, valStr, today)
            "happens_date" -> matchDate(task.happensDate, op, cond.days, valStr, today)
            "tag" -> matchListField(task.tags, op, valStr)
            "project" -> matchListField(task.effectiveProjects, op, valStr)
            "context" -> matchListField(task.contexts, op, valStr)
            "text" -> {
                val hay = "${task.title}\n${task.description.orEmpty()}"
                when (op) {
                    "contains" -> valStr != null && hay.contains(valStr, ignoreCase = true)
                    "not_contains" -> valStr == null || !hay.contains(valStr, ignoreCase = true)
                    "equals" -> hay.equals(valStr.orEmpty(), ignoreCase = true)
                    else -> true
                }
            }
            "custom_property" -> {
                val propKey = cond.propertyName ?: return true
                val rawVal = task.props[propKey]
                when (op) {
                    "is_null" -> rawVal == null || rawVal is kotlinx.serialization.json.JsonNull
                    "is_not_null" -> rawVal != null && rawVal !is kotlinx.serialization.json.JsonNull
                    "equals" -> propMatches(rawVal, valStr)
                    "not_equals" -> !propMatches(rawVal, valStr)
                    "contains" -> rawVal?.toString()?.contains(valStr.orEmpty(), ignoreCase = true) == true
                    else -> true
                }
            }
            else -> true
        }
    }

    private fun propMatches(elem: JsonElement?, target: String?): Boolean {
        if (elem == null || target == null) return false
        return when (elem) {
            is JsonPrimitive -> elem.content.equals(target, ignoreCase = true)
            is JsonArray -> elem.any { propMatches(it, target) }
            else -> elem.toString().equals(target, ignoreCase = true)
        }
    }

    private fun matchListField(values: List<String>, op: String, target: String?): Boolean {
        return when (op) {
            "is_null" -> values.isEmpty()
            "is_not_null" -> values.isNotEmpty()
            "equals", "contains" -> target != null && values.any { it.equals(target, ignoreCase = true) }
            "not_equals", "not_contains" -> target == null || values.none { it.equals(target, ignoreCase = true) }
            else -> true
        }
    }

    private fun matchDate(dateStr: String?, op: String, days: Int?, valStr: String?, today: LocalDate): Boolean {
        val parsed = dateStr?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return when (op) {
            "is_null" -> parsed == null
            "is_not_null" -> parsed != null
            "today" -> parsed == today
            "before_today", "is_overdue" -> parsed != null && parsed.isBefore(today)
            "after_today" -> parsed != null && parsed.isAfter(today)
            "in_next_days" -> {
                val n = (days ?: 7).toLong()
                parsed != null && !parsed.isBefore(today) && !parsed.isAfter(today.plusDays(n))
            }
            "in_prev_days" -> {
                val n = (days ?: 7).toLong()
                parsed != null && !parsed.isBefore(today.minusDays(n)) && !parsed.isAfter(today)
            }
            "equals" -> parsed != null && valStr != null && parsed.toString() == valStr.take(10)
            else -> true
        }
    }

    private fun buildComparator(criteria: List<SortCriterion>): Comparator<TaskItem> {
        return Comparator { a, b ->
            for (c in criteria) {
                val cmp = when (c.field.lowercase()) {
                    "duedate", "due" -> compareNullableStrings(a.dueDate, b.dueDate)
                    "scheduleddate", "scheduled" -> compareNullableStrings(a.scheduledDate, b.scheduledDate)
                    "startdate", "start" -> compareNullableStrings(a.startDate, b.startDate)
                    "completeddate", "completed" -> compareNullableStrings(a.completedAt, b.completedAt)
                    "cancelleddate", "cancelled" -> compareNullableStrings(a.cancelledAt, b.cancelledAt)
                    "datecreated", "created" -> compareNullableStrings(a.createdAt, b.createdAt)
                    "priority" -> a.priority.sortRank.compareTo(b.priority.sortRank)
                    "alphabetical", "title" -> a.title.lowercase().compareTo(b.title.lowercase())
                    else -> 0
                }
                if (cmp != 0) {
                    return@Comparator if (c.ascending) cmp else -cmp
                }
            }
            0
        }
    }

    private fun compareNullableStrings(a: String?, b: String?): Int {
        if (a == null && b == null) return 0
        if (a == null) return 1
        if (b == null) return -1
        return a.compareTo(b)
    }
}

object DefaultSpaces {
    fun all(): List<SpaceDefinition> = listOf(
        today(),
        inbox(),
        upcoming(),
        completedToday(),
        cancelled(),
        kanban()
    )

    fun today(): SpaceDefinition = SpaceDefinition(
        id = "default-today",
        slug = "today",
        name = "Today",
        displayOrder = 0,
        icon = "today",
        color = 4292131657L,
        quickFilterGroups = listOf(
            QuickFilterGroup(
                id = "default-today-overdue",
                name = "Overdue",
                colorIndex = 2,
                filterGroup = FilterGroup(
                    id = "default-today-g3",
                    conditions = listOf(FilterCondition(id = "default-today-c9", type = "due_date", operator = "is_overdue"))
                )
            ),
            QuickFilterGroup(
                id = "default-today-high-priority",
                name = "High priority",
                colorIndex = 7,
                filterGroup = FilterGroup(
                    id = "default-today-g4",
                    matchMode = "any",
                    conditions = listOf(
                        FilterCondition(id = "default-today-c10", type = "priority", operator = "equals", value = "TaskPriority.high"),
                        FilterCondition(id = "default-today-c11", type = "priority", operator = "equals", value = "TaskPriority.highest")
                    )
                )
            )
        ),
        sections = listOf(
            SpaceSection(
                id = "primary",
                kind = "taskQuery",
                groupBy = "happensDate",
                query = FilterGroupSet(
                    filterGroupsMatchMode = "all",
                    filterGroups = listOf(
                        FilterGroup(
                            id = "default-today-g1",
                            matchMode = "any",
                            conditions = listOf(
                                FilterCondition(type = "due_date", operator = "today"),
                                FilterCondition(type = "due_date", operator = "before_today"),
                                FilterCondition(type = "scheduled_date", operator = "today"),
                                FilterCondition(type = "scheduled_date", operator = "before_today"),
                                FilterCondition(type = "start_date", operator = "today"),
                                FilterCondition(type = "start_date", operator = "before_today")
                            )
                        ),
                        openStatusGroup("default-today-g2")
                    )
                ),
                sortCriteria = listOf(
                    SortCriterion("dueDate", true),
                    SortCriterion("priority", false),
                    SortCriterion("alphabetical", true)
                )
            )
        )
    )

    fun inbox(): SpaceDefinition = SpaceDefinition(
        id = "default-inbox",
        slug = "inbox",
        name = "Inbox",
        displayOrder = 1,
        icon = "inbox",
        color = 4283142345L,
        quickFilterGroups = listOf(
            QuickFilterGroup(
                id = "default-inbox-has-tags",
                name = "Has tags",
                colorIndex = 1,
                filterGroup = FilterGroup(conditions = listOf(FilterCondition(type = "tag", operator = "is_not_null")))
            ),
            QuickFilterGroup(
                id = "default-inbox-no-tags",
                name = "No tags",
                colorIndex = 9,
                filterGroup = FilterGroup(conditions = listOf(FilterCondition(type = "tag", operator = "is_null")))
            )
        ),
        sections = listOf(
            SpaceSection(
                id = "primary",
                kind = "taskQuery",
                query = FilterGroupSet(
                    filterGroupsMatchMode = "all",
                    filterGroups = listOf(
                        openStatusGroup("default-inbox-g1"),
                        FilterGroup(
                            id = "default-inbox-g2",
                            matchMode = "all",
                            conditions = listOf(
                                FilterCondition(type = "due_date", operator = "is_null"),
                                FilterCondition(type = "scheduled_date", operator = "is_null"),
                                FilterCondition(type = "start_date", operator = "is_null")
                            )
                        )
                    )
                ),
                sortCriteria = listOf(
                    SortCriterion("dateCreated", false),
                    SortCriterion("alphabetical", true)
                )
            )
        )
    )

    fun upcoming(): SpaceDefinition = SpaceDefinition(
        id = "default-upcoming",
        slug = "upcoming",
        name = "Upcoming",
        displayOrder = 2,
        icon = "clock",
        color = 4283410592L,
        quickFilterGroups = listOf(
            QuickFilterGroup(
                id = "default-upcoming-this-week",
                name = "This week",
                colorIndex = 0,
                filterGroup = FilterGroup(
                    matchMode = "any",
                    conditions = listOf(
                        FilterCondition(type = "due_date", operator = "in_next_days", days = 7),
                        FilterCondition(type = "scheduled_date", operator = "in_next_days", days = 7)
                    )
                )
            ),
            QuickFilterGroup(
                id = "default-upcoming-has-due-date",
                name = "Has due date",
                colorIndex = 1,
                filterGroup = FilterGroup(conditions = listOf(FilterCondition(type = "due_date", operator = "is_not_null")))
            )
        ),
        sections = listOf(
            SpaceSection(
                id = "primary",
                kind = "taskQuery",
                groupBy = "happensDate",
                groupSortAscending = true,
                query = FilterGroupSet(
                    filterGroupsMatchMode = "all",
                    filterGroups = listOf(
                        FilterGroup(
                            matchMode = "any",
                            conditions = listOf(
                                FilterCondition(type = "due_date", operator = "in_next_days", days = 14),
                                FilterCondition(type = "scheduled_date", operator = "in_next_days", days = 14),
                                FilterCondition(type = "start_date", operator = "in_next_days", days = 14)
                            )
                        ),
                        FilterGroup(
                            matchMode = "any",
                            conditions = listOf(
                                FilterCondition(type = "due_date", operator = "after_today"),
                                FilterCondition(type = "scheduled_date", operator = "after_today"),
                                FilterCondition(type = "start_date", operator = "after_today")
                            )
                        ),
                        openStatusGroup("default-upcoming-g3")
                    )
                ),
                sortCriteria = listOf(
                    SortCriterion("dueDate", true),
                    SortCriterion("priority", false),
                    SortCriterion("alphabetical", true)
                )
            )
        )
    )

    fun completedToday(): SpaceDefinition = SpaceDefinition(
        id = "default-completed-today",
        slug = "completed-today",
        name = "Completed Today",
        displayOrder = 3,
        icon = "checkmark",
        color = 4285507947L,
        sections = listOf(
            SpaceSection(
                id = "primary",
                kind = "taskQuery",
                query = FilterGroupSet(
                    filterGroups = listOf(
                        FilterGroup(
                            matchMode = "all",
                            conditions = listOf(
                                FilterCondition(type = "status", operator = "equals", value = "TaskStatus.done"),
                                FilterCondition(type = "completion_date", operator = "today")
                            )
                        )
                    )
                ),
                sortCriteria = listOf(
                    SortCriterion("completedDate", false),
                    SortCriterion("alphabetical", true)
                )
            )
        )
    )

    fun cancelled(): SpaceDefinition = SpaceDefinition(
        id = "default-cancelled",
        slug = "cancelled",
        name = "Cancelled",
        displayOrder = 4,
        icon = "cancel",
        color = 4287270808L,
        sections = listOf(
            SpaceSection(
                id = "primary",
                kind = "taskQuery",
                groupBy = "cancelledDate",
                query = FilterGroupSet(
                    filterGroups = listOf(
                        FilterGroup(
                            conditions = listOf(
                                FilterCondition(type = "status", operator = "equals", value = "TaskStatus.cancelled")
                            )
                        )
                    )
                ),
                sortCriteria = listOf(
                    SortCriterion("cancelledDate", false),
                    SortCriterion("alphabetical", true)
                )
            )
        )
    )

    fun kanban(): SpaceDefinition = SpaceDefinition(
        id = "default-kanban",
        slug = "kanban",
        name = "Kanban",
        displayOrder = 5,
        icon = "board",
        color = 4285694169L,
        sections = listOf(
            SpaceSection(
                id = "primary",
                kind = "taskQuery",
                groupBy = "status",
                kanbanMode = true,
                columnOrder = listOf("TODO", "PLANNED", "INPROGRESS", "ONHOLD", "DONE", "CANCELLED"),
                sortCriteria = listOf(SortCriterion("priority", false))
            )
        )
    )

    private fun openStatusGroup(id: String) = FilterGroup(
        id = id,
        matchMode = "all",
        conditions = listOf(
            FilterCondition(type = "status", operator = "not_equals", value = "TaskStatus.done"),
            FilterCondition(type = "status", operator = "not_equals", value = "TaskStatus.cancelled")
        )
    )
}
