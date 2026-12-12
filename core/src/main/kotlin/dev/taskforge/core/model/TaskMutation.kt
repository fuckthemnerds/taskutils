package dev.taskforge.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class NewTaskRequest(
    val title: String,
    val status: TaskStatus = TaskStatus.TODO,
    val priority: TaskPriority = TaskPriority.NONE,
    val dueDate: String? = null,
    val dueTime: String? = null,
    val scheduledDate: String? = null,
    val scheduledTime: String? = null,
    val startDate: String? = null,
    val startTime: String? = null,
    val project: String? = null,
    val projects: List<String> = emptyList(),
    val contexts: List<String> = emptyList(),
    val parent: String? = null,
    val dependsOn: List<String> = emptyList(),
    val onCompletion: OnCompletionAction = OnCompletionAction.KEEP,
    val durationMinutes: Int? = null,
    val tags: List<String> = emptyList(),
    val description: String? = null,
    val recurrence: RecurrenceRule? = null,
    val recurrenceLimit: String? = null,
    val reminderAt: String? = null,
    val props: Map<String, JsonElement> = emptyMap(),
    val assignId: Boolean = false,
    val explicitId: String? = null,
    val spaceId: String? = null,
    val inlineFileRelativePath: String? = null,
    val inlineFormatStyle: InlineFormatStyle? = null
) {
    val effectiveProjects: List<String>
        get() = (projects + listOfNotNull(project)).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

@Serializable
data class TaskMutation(
    val title: String? = null,
    val status: TaskStatus? = null,
    val priority: TaskPriority? = null,
    val dueDate: String? = null,
    val clearDueDate: Boolean = false,
    val dueTime: String? = null,
    val clearDueTime: Boolean = false,
    val scheduledDate: String? = null,
    val clearScheduledDate: Boolean = false,
    val scheduledTime: String? = null,
    val clearScheduledTime: Boolean = false,
    val startDate: String? = null,
    val clearStartDate: Boolean = false,
    val startTime: String? = null,
    val clearStartTime: Boolean = false,
    val project: String? = null,
    val projects: List<String>? = null,
    val clearProject: Boolean = false,
    val contexts: List<String>? = null,
    val parent: String? = null,
    val clearParent: Boolean = false,
    val dependsOn: List<String>? = null,
    val onCompletion: OnCompletionAction? = null,
    val durationMinutes: Int? = null,
    val clearDuration: Boolean = false,
    val tags: List<String>? = null,
    val addTags: List<String> = emptyList(),
    val removeTags: List<String> = emptyList(),
    val description: String? = null,
    val clearDescription: Boolean = false,
    val recurrence: RecurrenceRule? = null,
    val clearRecurrence: Boolean = false,
    val recurrenceLimit: String? = null,
    val reminderAt: String? = null,
    val clearReminderAt: Boolean = false,
    val appendLogEntry: String? = null,
    val appendNote: String? = null,
    val setProps: Map<String, JsonElement> = emptyMap(),
    val clearProps: List<String> = emptyList(),
    val skipOccurrenceDate: String? = null,
    val assignId: Boolean = false,
    val setId: String? = null,
    val ifHash: String? = null
)

@Serializable
enum class SmartView(val label: String) {
    TODAY("Today"),
    OVERDUE("Overdue"),
    UPCOMING("Upcoming"),
    INBOX("Inbox"),
    ALL("All")
}

@Serializable
enum class KanbanGroupBy(val label: String) {
    STATUS("Status"),
    PRIORITY("Priority"),
    PROJECT("Project"),
    TAG("Tag"),
    DUE_DATE("Due Date");

    companion object {
        fun fromString(raw: String?): KanbanGroupBy = when (raw?.trim()?.lowercase()?.replace('-', '_')) {
            "project", "projects" -> PROJECT
            "priority" -> PRIORITY
            "tag", "tags" -> TAG
            "due", "due_date", "duedate", "date", "happensdate" -> DUE_DATE
            else -> STATUS
        }
    }
}

@Serializable
data class TaskFilter(
    val smartView: SmartView = SmartView.ALL,
    val status: TaskStatus? = null,
    val project: String? = null,
    val tag: String? = null,
    val searchQuery: String? = null,
    val parent: String? = null,
    val includeCompleted: Boolean = true
)

@Serializable
data class KanbanColumn(
    val key: String,
    val title: String,
    val colorHex: String? = null,
    val tasks: List<TaskItem>
)

@Serializable
data class CalendarDayAgenda(
    val date: String,
    val tasks: List<TaskItem>
)
