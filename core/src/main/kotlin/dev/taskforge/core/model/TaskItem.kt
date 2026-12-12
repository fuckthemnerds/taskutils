package dev.taskforge.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.security.MessageDigest

@Serializable
enum class TaskStatus(val yamlValue: String, val checkboxChar: Char, val displayName: String) {
    TODO("todo", ' ', "To Do"),
    IN_PROGRESS("in_progress", '/', "In Progress"),
    PLANNED("planned", '>', "Planned"),
    ON_HOLD("on_hold", '!', "On Hold"),
    READY("ready", '*', "Ready"),
    BLOCKED("blocked", '#', "Blocked"),
    DEFERRED("deferred", '~', "Deferred"),
    SOMEDAY("someday", '?', "Someday"),
    DONE("done", 'x', "Done"),
    CANCELLED("cancelled", '-', "Cancelled");

    val isTerminal: Boolean
        get() = this == DONE || this == CANCELLED

    companion object {
        fun fromYaml(raw: String?): TaskStatus = fromAny(raw) ?: TODO

        fun fromAny(raw: String?): TaskStatus? {
            val cleaned = raw?.trim()?.removePrefix("TaskStatus.") ?: return null
            if (cleaned.length == 1) {
                return fromCheckboxOrNull(cleaned[0])
            }
            return when (cleaned.lowercase().replace('-', '_').replace(' ', '_')) {
                "todo", "open", "to_do" -> TODO
                "in_progress", "inprogress", "doing" -> IN_PROGRESS
                "planned" -> PLANNED
                "on_hold", "onhold" -> ON_HOLD
                "ready" -> READY
                "blocked" -> BLOCKED
                "deferred" -> DEFERRED
                "someday" -> SOMEDAY
                "done", "completed", "complete" -> DONE
                "cancelled", "canceled" -> CANCELLED
                else -> null
            }
        }

        fun fromCheckbox(ch: Char, customSymbols: Map<TaskStatus, Char> = emptyMap()): TaskStatus {
            return fromCheckboxOrNull(ch, customSymbols) ?: TODO
        }

        fun fromCheckboxOrNull(ch: Char, customSymbols: Map<TaskStatus, Char> = emptyMap()): TaskStatus? {
            if (customSymbols.isNotEmpty()) {
                customSymbols.entries.firstOrNull { it.value == ch }?.let { return it.key }
            }
            return when (ch) {
                ' ' -> TODO
                '/' -> IN_PROGRESS
                '>' -> PLANNED
                '!' -> ON_HOLD
                '*' -> READY
                '#' -> BLOCKED
                '~' -> DEFERRED
                '?' -> SOMEDAY
                'x', 'X' -> DONE
                '-' -> CANCELLED
                else -> null
            }
        }
    }
}

@Serializable
enum class TaskPriority(val yamlValue: String, val sortRank: Int, val emoji: String?, val displayName: String) {
    HIGHEST("highest", 5, "🔺", "Highest"),
    HIGH("high", 4, "⏫", "High"),
    MEDIUM("medium", 3, "🔼", "Medium"),
    NONE("none", 2, null, "Normal"),
    LOW("low", 1, "🔽", "Low"),
    LOWEST("lowest", 0, "⏬", "Lowest");

    companion object {
        val URGENT: TaskPriority = HIGHEST

        fun fromString(raw: String?): TaskPriority {
            val cleaned = raw?.trim()?.removePrefix("TaskPriority.")?.lowercase() ?: return NONE
            return when (cleaned) {
                "highest", "urgent", "p0" -> HIGHEST
                "high", "p1" -> HIGH
                "medium", "med", "normal", "p2" -> MEDIUM
                "low", "p3" -> LOW
                "lowest", "p4" -> LOWEST
                else -> NONE
            }
        }

        fun fromStringOrNull(raw: String?): TaskPriority? {
            val cleaned = raw?.trim()?.removePrefix("TaskPriority.")?.lowercase() ?: return null
            return when (cleaned) {
                "highest", "urgent", "p0" -> HIGHEST
                "high", "p1" -> HIGH
                "medium", "med", "normal", "p2" -> MEDIUM
                "none" -> NONE
                "low", "p3" -> LOW
                "lowest", "p4" -> LOWEST
                else -> null
            }
        }
    }
}

@Serializable
enum class OnCompletionAction(val yamlValue: String) {
    KEEP("keep"),
    ARCHIVE("archive"),
    DELETE("delete");

    companion object {
        fun fromString(raw: String?): OnCompletionAction {
            return when (raw?.trim()?.lowercase()) {
                "archive" -> ARCHIVE
                "delete" -> DELETE
                else -> KEEP
            }
        }
    }
}

@Serializable
enum class InlineFormatStyle {
    EMOJI,
    DATAVIEW
}

@Serializable
sealed class TaskSource {
    abstract val relativePath: String

    @Serializable
    data class YamlFile(override val relativePath: String) : TaskSource()

    @Serializable
    data class InlineLine(
        override val relativePath: String,
        val lineNumber: Int,
        val rawLine: String,
        val formatStyle: InlineFormatStyle = InlineFormatStyle.DATAVIEW,
        val indentSpaces: Int = 0
    ) : TaskSource()
}

@Serializable
data class TaskItem(
    val id: String,
    val stableId: String? = null,
    val title: String,
    val status: TaskStatus = TaskStatus.TODO,
    val priority: TaskPriority = TaskPriority.NONE,
    val dueDate: String? = null,
    val dueTime: String? = null,
    val scheduledDate: String? = null,
    val scheduledTime: String? = null,
    val startDate: String? = null,
    val startTime: String? = null,
    val createdAt: String? = null,
    val modifiedAt: String? = null,
    val completedAt: String? = null,
    val cancelledAt: String? = null,
    val project: String? = null,
    val projects: List<String> = listOfNotNull(project),
    val contexts: List<String> = emptyList(),
    val parent: String? = null,
    val parentId: String? = null,
    val depth: Int = 0,
    val dependsOn: List<String> = emptyList(),
    val onCompletion: OnCompletionAction = OnCompletionAction.KEEP,
    val durationMinutes: Int? = null,
    val tags: List<String> = emptyList(),
    val description: String? = null,
    val recurrence: RecurrenceRule? = null,
    val recurrenceLimit: String? = null,
    val completeInstances: List<String> = emptyList(),
    val skippedInstances: List<String> = emptyList(),
    val reminderAt: String? = null,
    val bodyMarkdown: String = "",
    val props: Map<String, JsonElement> = emptyMap(),
    val noteProps: Map<String, JsonElement> = emptyMap(),
    val meetingEvent: String? = null,
    val meetingSeries: String? = null,
    val meetingDate: String? = null,
    val contentHash: String = "",
    val source: TaskSource
) {
    val isYaml: Boolean get() = source is TaskSource.YamlFile
    val isInline: Boolean get() = source is TaskSource.InlineLine
    val deeplink: String get() = "taskforge:///task/${stableId ?: id}"
    val happensDate: String? get() = listOfNotNull(startDate, scheduledDate, dueDate).minOrNull()
    val effectiveProjects: List<String>
        get() = if (projects.isNotEmpty()) projects else listOfNotNull(project)

    companion object {
        fun computeContentHash(raw: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}
