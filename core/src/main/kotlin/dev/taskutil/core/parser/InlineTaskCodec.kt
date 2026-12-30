package dev.taskutil.core.parser

import dev.taskutil.core.config.VaultDialect
import dev.taskutil.core.model.InlineFormatStyle
import dev.taskutil.core.model.NewTaskRequest
import dev.taskutil.core.model.OnCompletionAction
import dev.taskutil.core.model.RecurrenceRule
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskMutation
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskSource
import dev.taskutil.core.model.TaskStatus
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

object InlineTaskCodec {
    private val TASK_LINE_REGEX = Regex("^(\\s*)([-*+]\\s+)\\[(.)\\]\\s+(.*)$")
    private val BRACKET_FIELD_REGEX = Regex("[\\[\\(]([^\\]\\):]+)::\\s*([^\\]\\)]*)[\\]\\)]")
    private val EMOJI_DUE_REGEX = Regex("📅\\s*(\\d{4}-\\d{2}-\\d{2})")
    private val EMOJI_SCHEDULED_REGEX = Regex("⏳\\s*(\\d{4}-\\d{2}-\\d{2})")
    private val EMOJI_START_REGEX = Regex("🛫\\s*(\\d{4}-\\d{2}-\\d{2})")
    private val EMOJI_CREATED_REGEX = Regex("➕\\s*(\\d{4}-\\d{2}-\\d{2})")
    private val EMOJI_COMPLETED_REGEX = Regex("✅\\s*(\\d{4}-\\d{2}-\\d{2})")
    private val EMOJI_CANCELLED_REGEX = Regex("❌\\s*(\\d{4}-\\d{2}-\\d{2})")
    private val EMOJI_REMINDER_REGEX = Regex("⏰\\s*(\\d{4}-\\d{2}-\\d{2}(?:[T ]\\d{2}:\\d{2})?)")
    private val EMOJI_ID_REGEX = Regex("🆔\\s*([A-Za-z0-9_-]+)")
    private val EMOJI_DEPENDS_REGEX = Regex("⛔\\s*([A-Za-z0-9_,-]+)")
    private val EMOJI_DURATION_REGEX = Regex("⏲️\\s*(\\d+)m?")
    private val EMOJI_REC_LIMIT_REGEX = Regex("🔢\\s*(\\S+)")
    private val EMOJI_ON_COMPLETION_REGEX = Regex("🏁\\s*(delete|archive|keep)", RegexOption.IGNORE_CASE)
    private val EMOJI_RECURRENCE_REGEX = Regex(
        "🔁\\s*(every\\s+(?:\\d+\\s+)?(?:day|days|daily|week|weeks|weekly|month|months|monthly|year|years|yearly|weekday)(?:\\s+on\\s+[a-z,\\s]+?)?(?:\\s+when\\s+done)?)(?=\\s+(?:📅|⏳|🛫|➕|✅|❌|⏰|🆔|⛔|🔺|⏫|🔼|🔽|⏬|#|@|\\+|\\[|$)|$)",
        RegexOption.IGNORE_CASE
    )
    private val TAG_REGEX = Regex("(?:^|\\s)#([a-zA-Z0-9_/-]+)")
    private val CONTEXT_REGEX = Regex("(?:^|\\s)@([a-zA-Z0-9_/-]+)")
    private val PLUS_WIKILINK_REGEX = Regex("(?:^|\\s)\\+\\[\\[([^\\]|]+)(?:\\|[^\\]]*)?\\]\\]")
    private val PLUS_PROJ_REGEX = Regex("(?:^|\\s)\\+([a-zA-Z0-9_-]+)")
    private val WIKILINK_REGEX = Regex("\\[\\[([^\\]|]+)(?:\\|[^\\]]*)?\\]\\]")

    private val BUILTIN_BRACKET_KEYS = setOf(
        "due", "scheduled", "start", "completion", "completed", "cancelled", "canceled",
        "created", "priority", "repeat", "recurrence", "oncompletion", "id", "dependson",
        "duration", "project", "recurrencelimit", "dueattime", "scheduledtime", "starttime",
        "taskutilpending", "reminder"
    )

    fun parseFile(
        relativePath: String,
        content: String,
        dialect: VaultDialect = VaultDialect.taskUtilDefaultPreset()
    ): List<TaskItem> {
        val doc = FrontmatterDocument.parse(content)
        val noteProps = linkedMapOf<String, JsonElement>()
        for (key in doc.allKeys()) {
            doc.getJsonValue(key)?.let { noteProps[key] = it }
        }
        val meetingEvent = doc.getScalar("event")
        val meetingSeries = doc.getScalar("event_series")
        val meetingDate = doc.getScalar("event_date")
        val fmTags = if (dialect.inferTagsFromFrontmatter) {
            doc.getList("tags").map { it.removePrefix("#").trim() }.filter { it.isNotEmpty() }
        } else emptyList()

        val lines = content.split('\n')
        val result = mutableListOf<TaskItem>()
        var inCodeFence = false
        var inFrontmatter = false

        // Stack of (indentSpaces, taskTitle, taskCorpusOrStableId)
        val parentStack = mutableListOf<Triple<Int, String, String>>()

        lines.forEachIndexed { index, rawLineWithCr ->
            val line = rawLineWithCr.trimEnd('\r')
            val trimmed = line.trim()

            if (index == 0 && trimmed == "---") {
                inFrontmatter = true
                return@forEachIndexed
            }
            if (inFrontmatter) {
                if (trimmed == "---" || trimmed == "...") {
                    inFrontmatter = false
                }
                return@forEachIndexed
            }

            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inCodeFence = !inCodeFence
                return@forEachIndexed
            }
            if (inCodeFence) return@forEachIndexed

            val task = parseLine(relativePath, index + 1, line, dialect)
            if (task != null) {
                val indent = (task.source as TaskSource.InlineLine).indentSpaces
                while (parentStack.isNotEmpty() && parentStack.last().first >= indent) {
                    parentStack.removeAt(parentStack.lastIndex)
                }
                val parentEntry = parentStack.lastOrNull()
                val enriched = task.copy(
                    tags = (task.tags + fmTags).distinct(),
                    parent = parentEntry?.second ?: task.parent,
                    parentId = parentEntry?.third ?: task.parentId,
                    depth = parentStack.size,
                    noteProps = noteProps,
                    meetingEvent = meetingEvent,
                    meetingSeries = meetingSeries,
                    meetingDate = meetingDate
                )
                result.add(enriched)
                parentStack.add(Triple(indent, enriched.title, enriched.stableId ?: enriched.id))
            }
        }
        return result
    }

    fun parseLine(
        relativePath: String,
        lineNumber: Int,
        rawLine: String,
        dialect: VaultDialect = VaultDialect.taskUtilDefaultPreset()
    ): TaskItem? {
        val match = TASK_LINE_REGEX.matchEntire(rawLine) ?: return null
        val indentStr = match.groupValues[1]
        val indentSpaces = indentStr.length
        val statusChar = match.groupValues[3].firstOrNull() ?: ' '
        val status = TaskStatus.fromCheckbox(statusChar, dialect.inline.statusSymbols)
        var text = match.groupValues[4].trim()

        var dueDate: String? = null
        var dueTime: String? = null
        var scheduledDate: String? = null
        var scheduledTime: String? = null
        var startDate: String? = null
        var startTime: String? = null
        var createdAt: String? = null
        var completedAt: String? = null
        var cancelledAt: String? = null
        var reminderAt: String? = null
        var recurrence: RecurrenceRule? = null
        var recurrenceLimit: String? = null
        var stableId: String? = null
        var durationMinutes: Int? = null
        var onCompletion = OnCompletionAction.KEEP
        var priority = TaskPriority.NONE
        val dependsOn = mutableListOf<String>()
        val extraProjects = mutableListOf<String>()
        val customProps = linkedMapOf<String, JsonElement>()
        var hasBracket = false
        var hasEmoji = false

        // Parse Bracket [key:: value] and (key:: value) fields
        BRACKET_FIELD_REGEX.findAll(text).forEach { m ->
            val rawKey = m.groupValues[1].trim()
            val key = rawKey.lowercase()
            val value = m.groupValues[2].trim()
            if (key in BUILTIN_BRACKET_KEYS) {
                hasBracket = true
                when (key) {
                    "due" -> dueDate = value.take(10)
                    "dueattime" -> dueTime = value
                    "scheduled" -> scheduledDate = value.take(10)
                    "scheduledtime" -> scheduledTime = value
                    "start" -> startDate = value.take(10)
                    "starttime" -> startTime = value
                    "created" -> createdAt = value
                    "completion", "completed" -> completedAt = value
                    "cancelled", "canceled" -> cancelledAt = value
                    "priority" -> priority = TaskPriority.fromString(value)
                    "repeat", "recurrence" -> recurrence = RecurrenceRule.parse(value)
                    "recurrencelimit" -> recurrenceLimit = value
                    "reminder" -> reminderAt = value.replace(' ', 'T')
                    "id" -> stableId = value.takeIf { it.isNotBlank() }
                    "dependson" -> dependsOn.addAll(value.split(',').map { it.trim() }.filter { it.isNotEmpty() })
                    "duration" -> durationMinutes = value.removeSuffix("m").trim().toIntOrNull()
                    "oncompletion" -> onCompletion = OnCompletionAction.fromString(value)
                    "project" -> extraProjects.add(YamlTaskCodec.unwrapWikilink(value) ?: value)
                }
            } else {
                customProps[rawKey] = parseInlinePropValue(value)
            }
        }
        text = BRACKET_FIELD_REGEX.replace(text, " ")

        // Parse Emoji tokens
        EMOJI_DUE_REGEX.find(text)?.let { hasEmoji = true; dueDate = it.groupValues[1]; text = text.replace(it.value, " ") }
        EMOJI_SCHEDULED_REGEX.find(text)?.let { hasEmoji = true; scheduledDate = it.groupValues[1]; text = text.replace(it.value, " ") }
        EMOJI_START_REGEX.find(text)?.let { hasEmoji = true; startDate = it.groupValues[1]; text = text.replace(it.value, " ") }
        EMOJI_CREATED_REGEX.find(text)?.let { hasEmoji = true; createdAt = it.groupValues[1]; text = text.replace(it.value, " ") }
        EMOJI_COMPLETED_REGEX.find(text)?.let { hasEmoji = true; completedAt = it.groupValues[1]; text = text.replace(it.value, " ") }
        EMOJI_CANCELLED_REGEX.find(text)?.let { hasEmoji = true; cancelledAt = it.groupValues[1]; text = text.replace(it.value, " ") }
        EMOJI_REMINDER_REGEX.find(text)?.let { hasEmoji = true; reminderAt = it.groupValues[1].replace(' ', 'T'); text = text.replace(it.value, " ") }
        EMOJI_ID_REGEX.find(text)?.let { hasEmoji = true; stableId = it.groupValues[1]; text = text.replace(it.value, " ") }
        EMOJI_DEPENDS_REGEX.find(text)?.let {
            hasEmoji = true
            dependsOn.addAll(it.groupValues[1].split(',').map { d -> d.trim() }.filter { d -> d.isNotEmpty() })
            text = text.replace(it.value, " ")
        }
        EMOJI_DURATION_REGEX.find(text)?.let { hasEmoji = true; durationMinutes = it.groupValues[1].toIntOrNull(); text = text.replace(it.value, " ") }
        EMOJI_REC_LIMIT_REGEX.find(text)?.let { hasEmoji = true; recurrenceLimit = it.groupValues[1]; text = text.replace(it.value, " ") }
        EMOJI_ON_COMPLETION_REGEX.find(text)?.let { hasEmoji = true; onCompletion = OnCompletionAction.fromString(it.groupValues[1]); text = text.replace(it.value, " ") }
        EMOJI_RECURRENCE_REGEX.find(text)?.let { hasEmoji = true; recurrence = RecurrenceRule.parse(it.groupValues[1]); text = text.replace(it.value, " ") }

        // Priority emojis
        when {
            text.contains("🔺") -> { hasEmoji = true; priority = TaskPriority.HIGHEST; text = text.replace("🔺", " ") }
            text.contains("⏫") -> { hasEmoji = true; priority = TaskPriority.HIGH; text = text.replace("⏫", " ") }
            text.contains("🔼") -> { hasEmoji = true; priority = TaskPriority.MEDIUM; text = text.replace("🔼", " ") }
            text.contains("🔽") -> { hasEmoji = true; priority = TaskPriority.LOW; text = text.replace("🔽", " ") }
            text.contains("⏬") -> { hasEmoji = true; priority = TaskPriority.LOWEST; text = text.replace("⏬", " ") }
        }

        val tags = TAG_REGEX.findAll(text).map { it.groupValues[1] }.distinct().toList()
        text = TAG_REGEX.replace(text, " ")
        val contexts = CONTEXT_REGEX.findAll(text).map { it.groupValues[1] }.distinct().toList()
        text = CONTEXT_REGEX.replace(text, " ")

        PLUS_WIKILINK_REGEX.findAll(text).forEach { extraProjects.add(it.groupValues[1].trim()) }
        text = PLUS_WIKILINK_REGEX.replace(text, " ")
        PLUS_PROJ_REGEX.findAll(text).forEach { extraProjects.add(it.groupValues[1].trim()) }
        text = PLUS_PROJ_REGEX.replace(text, " ")
        WIKILINK_REGEX.findAll(text).forEach { m ->
            val proj = m.groupValues[1].trim()
            if (proj.isNotEmpty() && extraProjects.none { p -> p.equals(proj, ignoreCase = true) }) {
                extraProjects.add(proj)
            }
        }
        text = WIKILINK_REGEX.replace(text, " ")
        val projects = extraProjects.distinct()

        val cleanedTitle = text.replace(Regex("\\s+"), " ").trim()
        val style = when {
            hasEmoji && !hasBracket -> InlineFormatStyle.EMOJI
            hasBracket && !hasEmoji -> InlineFormatStyle.BRACKET
            else -> dialect.inline.writeFormat
        }
        val contentHash = TaskItem.computeContentHash(rawLine)
        val corpusId = "inline:$relativePath:$lineNumber:${contentHash.take(8)}"

        return TaskItem(
            id = corpusId,
            stableId = stableId,
            title = cleanedTitle,
            status = status,
            priority = priority,
            dueDate = dueDate,
            dueTime = dueTime,
            scheduledDate = scheduledDate,
            scheduledTime = scheduledTime,
            startDate = startDate,
            startTime = startTime,
            createdAt = createdAt,
            completedAt = completedAt,
            cancelledAt = cancelledAt,
            project = projects.firstOrNull(),
            projects = projects,
            contexts = contexts,
            dependsOn = dependsOn.distinct(),
            onCompletion = onCompletion,
            durationMinutes = durationMinutes,
            tags = tags,
            recurrence = recurrence,
            recurrenceLimit = recurrenceLimit,
            reminderAt = reminderAt,
            props = customProps,
            contentHash = contentHash,
            source = TaskSource.InlineLine(
                relativePath = relativePath,
                lineNumber = lineNumber,
                rawLine = rawLine,
                formatStyle = style,
                indentSpaces = indentSpaces
            )
        )
    }

    fun formatNewLine(
        request: NewTaskRequest,
        today: LocalDate = LocalDate.now(),
        dialect: VaultDialect = VaultDialect.taskUtilDefaultPreset()
    ): String {
        val style = request.inlineFormatStyle ?: dialect.inline.writeFormat
        val stampId = request.explicitId?.takeIf { it.isNotBlank() }
            ?: if (request.assignId || dialect.newTaskDefaults.stampTaskIds) YamlTaskCodec.generateId("id") else null

        val task = TaskItem(
            id = "temp",
            stableId = stampId,
            title = request.title.trim(),
            status = request.status,
            priority = request.priority,
            dueDate = request.dueDate,
            dueTime = request.dueTime,
            scheduledDate = request.scheduledDate,
            scheduledTime = request.scheduledTime,
            startDate = request.startDate,
            startTime = request.startTime,
            createdAt = if (dialect.newTaskDefaults.includeCreatedDateOnNewTasks) today.toString() else null,
            completedAt = if (request.status == TaskStatus.DONE) today.toString() else null,
            cancelledAt = if (request.status == TaskStatus.CANCELLED) today.toString() else null,
            project = request.effectiveProjects.firstOrNull(),
            projects = request.effectiveProjects,
            contexts = request.contexts,
            dependsOn = request.dependsOn,
            onCompletion = request.onCompletion,
            durationMinutes = request.durationMinutes,
            tags = request.tags,
            recurrence = request.recurrence,
            recurrenceLimit = request.recurrenceLimit,
            reminderAt = request.reminderAt,
            props = request.props,
            source = TaskSource.InlineLine(
                relativePath = request.inlineFileRelativePath ?: "",
                lineNumber = 1,
                rawLine = "",
                formatStyle = style
            )
        )
        return renderTaskLine("- ", task)
    }

    fun applyMutation(
        existingTask: TaskItem,
        mutation: TaskMutation,
        today: LocalDate = LocalDate.now(),
        dialect: VaultDialect = VaultDialect.taskUtilDefaultPreset()
    ): String {
        val source = existingTask.source as? TaskSource.InlineLine
            ?: error("InlineTaskCodec.applyMutation requires InlineLine source")
        val match = TASK_LINE_REGEX.matchEntire(source.rawLine)
        val prefix = if (match != null) "${match.groupValues[1]}${match.groupValues[2]}" else "- "

        val newStatus = mutation.status ?: existingTask.status
        val newTitle = mutation.title?.trim() ?: existingTask.title
        val newPriority = mutation.priority ?: existingTask.priority
        val newDue = when {
            mutation.clearDueDate -> null
            mutation.dueDate != null -> mutation.dueDate
            else -> existingTask.dueDate
        }
        val newDueTime = when {
            mutation.clearDueTime || mutation.clearDueDate -> null
            mutation.dueTime != null -> mutation.dueTime
            else -> existingTask.dueTime
        }
        val newScheduled = when {
            mutation.clearScheduledDate -> null
            mutation.scheduledDate != null -> mutation.scheduledDate
            else -> existingTask.scheduledDate
        }
        val newScheduledTime = when {
            mutation.clearScheduledTime || mutation.clearScheduledDate -> null
            mutation.scheduledTime != null -> mutation.scheduledTime
            else -> existingTask.scheduledTime
        }
        val newStart = when {
            mutation.clearStartDate -> null
            mutation.startDate != null -> mutation.startDate
            else -> existingTask.startDate
        }
        val newStartTime = when {
            mutation.clearStartTime || mutation.clearStartDate -> null
            mutation.startTime != null -> mutation.startTime
            else -> existingTask.startTime
        }
        val newRecurrence = when {
            mutation.clearRecurrence -> null
            mutation.recurrence != null -> mutation.recurrence
            else -> existingTask.recurrence
        }
        val newReminder = when {
            mutation.clearReminderAt -> null
            mutation.reminderAt != null -> mutation.reminderAt
            else -> existingTask.reminderAt
        }
        val newProjects = when {
            mutation.clearProject -> emptyList()
            mutation.projects != null -> mutation.projects
            !mutation.project.isNullOrBlank() -> listOf(mutation.project)
            else -> existingTask.effectiveProjects
        }
        val newContexts = mutation.contexts ?: existingTask.contexts
        val newDependsOn = mutation.dependsOn ?: existingTask.dependsOn
        val newDuration = when {
            mutation.clearDuration -> null
            mutation.durationMinutes != null -> mutation.durationMinutes
            else -> existingTask.durationMinutes
        }
        val newOnCompletion = mutation.onCompletion ?: existingTask.onCompletion

        val baseTags = (mutation.tags ?: existingTask.tags).toMutableList()
        for (add in mutation.addTags) {
            val c = add.removePrefix("#").trim()
            if (c.isNotEmpty() && baseTags.none { it.equals(c, ignoreCase = true) }) baseTags.add(c)
        }
        val remLower = mutation.removeTags.map { it.removePrefix("#").trim().lowercase() }.toSet()
        val newTags = baseTags.filterNot { it.lowercase() in remLower }.distinct()

        val newProps = existingTask.props.toMutableMap()
        mutation.clearProps.forEach { newProps.remove(it) }
        mutation.setProps.forEach { (k, v) -> newProps[k] = v }

        val newStableId = when {
            !mutation.setId.isNullOrBlank() -> mutation.setId
            !existingTask.stableId.isNullOrBlank() -> existingTask.stableId
            mutation.assignId || dialect.newTaskDefaults.stampTaskIds -> YamlTaskCodec.generateId("id")
            else -> null
        }

        val newCompleted = when (newStatus) {
            TaskStatus.DONE -> existingTask.completedAt?.take(10) ?: today.toString()
            else -> null
        }
        val newCancelled = when (newStatus) {
            TaskStatus.CANCELLED -> existingTask.cancelledAt?.take(10) ?: today.toString()
            else -> null
        }

        val updated = existingTask.copy(
            stableId = newStableId,
            title = newTitle,
            status = newStatus,
            priority = newPriority,
            dueDate = newDue,
            dueTime = newDueTime,
            scheduledDate = newScheduled,
            scheduledTime = newScheduledTime,
            startDate = newStart,
            startTime = newStartTime,
            completedAt = newCompleted,
            cancelledAt = newCancelled,
            project = newProjects.firstOrNull(),
            projects = newProjects,
            contexts = newContexts,
            dependsOn = newDependsOn,
            onCompletion = newOnCompletion,
            durationMinutes = newDuration,
            tags = newTags,
            recurrence = newRecurrence,
            recurrenceLimit = mutation.recurrenceLimit ?: existingTask.recurrenceLimit,
            reminderAt = newReminder,
            props = newProps
        )
        return renderTaskLine(prefix, updated)
    }

    fun renderTaskLine(prefix: String, task: TaskItem): String {
        val source = task.source as? TaskSource.InlineLine
        val style = source?.formatStyle ?: InlineFormatStyle.BRACKET
        val parts = mutableListOf<String>()
        parts.add("$prefix[${task.status.checkboxChar}] ${task.title}")

        for (ctx in task.contexts) {
            val norm = ctx.removePrefix("@")
            if (!task.title.contains("@$norm")) {
                parts.add("@$norm")
            }
        }
        for (proj in task.effectiveProjects) {
            if (!task.title.contains("[[$proj")) {
                parts.add("[[$proj]]")
            }
        }
        for (tag in task.tags) {
            val normalized = tag.removePrefix("#")
            if (!task.title.contains("#$normalized")) {
                parts.add("#$normalized")
            }
        }
        for ((k, v) in task.props) {
            parts.add("[$k:: ${formatInlinePropValue(v)}]")
        }
        task.dueTime?.let { parts.add("[dueAtTime:: $it]") }
        task.scheduledTime?.let { parts.add("[scheduledTime:: $it]") }
        task.startTime?.let { parts.add("[startTime:: $it]") }

        if (style == InlineFormatStyle.BRACKET) {
            task.durationMinutes?.let { parts.add("[duration:: $it]") }
            task.recurrenceLimit?.let { parts.add("[recurrenceLimit:: $it]") }
            if (task.onCompletion != OnCompletionAction.KEEP) parts.add("[onCompletion:: ${task.onCompletion.yamlValue}]")
            if (task.priority != TaskPriority.NONE) parts.add("[priority:: ${task.priority.yamlValue}]")
            task.recurrence?.let { parts.add("[repeat:: ${it.toEmojiPhrase()}]") }
            task.startDate?.let { parts.add("[start:: $it]") }
            task.scheduledDate?.let { parts.add("[scheduled:: $it]") }
            task.dueDate?.let { parts.add("[due:: $it]") }
            task.reminderAt?.let { parts.add("[reminder:: $it]") }
            task.createdAt?.take(10)?.let { parts.add("[created:: $it]") }
            if (task.status == TaskStatus.DONE) {
                task.completedAt?.take(10)?.let { parts.add("[completion:: $it]") }
            } else if (task.status == TaskStatus.CANCELLED) {
                task.cancelledAt?.take(10)?.let { parts.add("[cancelled:: $it]") }
            }
            if (task.dependsOn.isNotEmpty()) parts.add("[dependsOn:: ${task.dependsOn.joinToString(",")}]")
            task.stableId?.let { parts.add("[id:: $it]") }
        } else {
            task.durationMinutes?.let { parts.add("⏲️ ${it}m") }
            task.recurrenceLimit?.let { parts.add("🔢 $it") }
            if (task.onCompletion != OnCompletionAction.KEEP) parts.add("🏁 ${task.onCompletion.yamlValue}")
            task.priority.emoji?.let { parts.add(it) }
            task.recurrence?.let { parts.add("🔁 ${it.toEmojiPhrase()}") }
            task.startDate?.let { parts.add("🛫 $it") }
            task.scheduledDate?.let { parts.add("⏳ $it") }
            task.dueDate?.let { parts.add("📅 $it") }
            task.reminderAt?.let { parts.add("⏰ ${it.replace('T', ' ')}") }
            task.createdAt?.take(10)?.let { parts.add("➕ $it") }
            if (task.status == TaskStatus.DONE) {
                task.completedAt?.take(10)?.let { parts.add("✅ $it") }
            } else if (task.status == TaskStatus.CANCELLED) {
                task.cancelledAt?.take(10)?.let { parts.add("❌ $it") }
            }
            if (task.dependsOn.isNotEmpty()) parts.add("⛔ ${task.dependsOn.joinToString(",")}")
            task.stableId?.let { parts.add("🆔 $it") }
        }

        return parts.joinToString(" ")
    }

    fun replaceLineInFile(
        fileContent: String,
        lineNumber: Int,
        expectedRawLine: String,
        newLine: String,
        insertExtraLineBefore: String? = null
    ): String = editLineInFile(fileContent, lineNumber, expectedRawLine) { lines, targetIndex ->
        lines[targetIndex] = newLine
        if (insertExtraLineBefore != null) {
            lines.add(targetIndex, insertExtraLineBefore)
        }
    }

    fun deleteLineInFile(
        fileContent: String,
        lineNumber: Int,
        expectedRawLine: String
    ): String = editLineInFile(fileContent, lineNumber, expectedRawLine) { lines, targetIndex ->
        lines.removeAt(targetIndex)
    }

    private fun editLineInFile(
        fileContent: String,
        lineNumber: Int,
        expectedRawLine: String,
        transform: (MutableList<String>, Int) -> Unit
    ): String {
        val newline = if (fileContent.contains("\r\n")) "\r\n" else "\n"
        val lines = fileContent.replace("\r\n", "\n").split('\n').toMutableList()
        val zeroIdx = lineNumber - 1
        val targetIndex = when {
            zeroIdx in lines.indices && lines[zeroIdx] == expectedRawLine -> zeroIdx
            else -> lines.indexOfFirst { it == expectedRawLine }
        }
        if (targetIndex < 0) {
            error("Target inline task line not found in file: $expectedRawLine")
        }
        transform(lines, targetIndex)
        return lines.joinToString(newline)
    }

    private fun parseInlinePropValue(raw: String): JsonElement {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return JsonNull
        if (trimmed.equals("true", ignoreCase = true)) return JsonPrimitive(true)
        if (trimmed.equals("false", ignoreCase = true)) return JsonPrimitive(false)
        trimmed.toLongOrNull()?.let { return JsonPrimitive(it) }
        trimmed.toDoubleOrNull()?.let { return JsonPrimitive(it) }
        if (trimmed.contains("\",") || (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.count { it == '"' } >= 4)) {
            val items = trimmed.split(',').map { it.trim().removeSurrounding("\"") }
            return JsonArray(items.map { JsonPrimitive(it) })
        }
        return JsonPrimitive(trimmed.removeSurrounding("\""))
    }

    private fun formatInlinePropValue(elem: JsonElement): String {
        return when (elem) {
            is JsonNull -> ""
            is JsonPrimitive -> elem.content
            is JsonArray -> elem.joinToString(", ") {
                if (it is JsonPrimitive && it.isString) "\"${it.content}\"" else it.toString()
            }
            else -> elem.toString()
        }
    }
}
