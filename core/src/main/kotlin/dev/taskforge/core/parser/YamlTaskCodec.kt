package dev.taskforge.core.parser

import dev.taskforge.core.config.VaultDialect
import dev.taskforge.core.model.NewTaskRequest
import dev.taskforge.core.model.OnCompletionAction
import dev.taskforge.core.model.ProjectItem
import dev.taskforge.core.model.ProjectType
import dev.taskforge.core.model.RecurrenceRule
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.model.TaskMutation
import dev.taskforge.core.model.TaskPriority
import dev.taskforge.core.model.TaskSource
import dev.taskforge.core.model.TaskStatus
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

object YamlTaskCodec {
    private val TIMESTAMP_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
    private val LOG_TIMESTAMP_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val WIKILINK_REGEX = Regex("^\\[\\[([^\\]|]+)(?:\\|[^\\]]*)?\\]\\]$")
    private val DUE_TIME_REGEX = Regex("^(\\d{4}-\\d{2}-\\d{2})[T ](\\d{2}:\\d{2})(?::\\d{2})?$")

    fun isTaskNote(relativePath: String, doc: FrontmatterDocument, dialect: VaultDialect): Boolean {
        val normalized = relativePath.replace('\\', '/')
        val tn = dialect.tasknotes
        if (!tn.enabled) return false

        val typeVal = doc.getScalar("type")?.lowercase()
        if (typeVal == "project" || typeVal == "area") return false

        val inTaskFolder = normalized.startsWith("${tn.folder.trimEnd('/')}/", ignoreCase = true) ||
            normalized.startsWith("${tn.archiveFolder.trimEnd('/')}/", ignoreCase = true) ||
            normalized.startsWith("BeautyTasks/Items/", ignoreCase = true)

        if (!inTaskFolder && doc.hasKey("event") && doc.hasKey("event_date")) return false
        if (normalized.startsWith("BeautyTasks/Items/", ignoreCase = true) && typeVal == "task") return true

        return when (tn.identificationMethod.lowercase()) {
            "tag" -> {
                val targetTag = tn.identificationTag?.removePrefix("#")?.lowercase()
                val tags = doc.getList(tn.fieldNames.tags).map { it.removePrefix("#").lowercase() }
                (targetTag != null && targetTag in tags) || (inTaskFolder && doc.hasKey(tn.fieldNames.status))
            }
            else -> {
                val propName = tn.identificationPropertyName ?: tn.fieldNames.status
                val propVal = tn.identificationPropertyValue
                if (propVal != null) {
                    doc.getScalar(propName).equals(propVal, ignoreCase = true) ||
                        (inTaskFolder && doc.hasKey(tn.fieldNames.status))
                } else {
                    inTaskFolder && doc.hasKey(propName)
                }
            }
        }
    }

    fun parseTask(
        relativePath: String,
        content: String,
        dialect: VaultDialect = VaultDialect.taskForgeDefaultPreset()
    ): TaskItem? {
        val doc = FrontmatterDocument.parse(content)
        if (!isTaskNote(relativePath, doc, dialect)) return null

        val fn = dialect.tasknotes.fieldNames
        val fileTitle = relativePath.substringAfterLast('/').removeSuffix(".md")
        val title = doc.getScalar(fn.title)?.takeIf { it.isNotBlank() } ?: fileTitle
        val rawStableId = doc.getScalar(fn.userTaskId)?.takeIf { it.isNotBlank() }
        val corpusId = rawStableId ?: "tf-${TaskItem.computeContentHash(relativePath)}"

        val status = TaskStatus.fromYaml(doc.getScalar(fn.status) ?: doc.getScalar("status"))
        val priority = TaskPriority.fromString(doc.getScalar(fn.priority) ?: doc.getScalar("priority"))

        val (dueDate, dueTime) = splitDateAndTime(doc.getScalar(fn.due) ?: doc.getScalar("due"))
        val (scheduledDate, scheduledTime) = splitDateAndTime(doc.getScalar(fn.scheduled) ?: doc.getScalar("scheduled"))
        val (startDate, startTime) = splitDateAndTime(doc.getScalar(fn.start) ?: doc.getScalar("start"))

        val createdAt = doc.getScalar(fn.created) ?: doc.getScalar("created") ?: doc.getScalar("dateCreated")
        val modifiedAt = doc.getScalar(fn.modified) ?: doc.getScalar("dateModified")
        val completedAt = doc.getScalar(fn.completed) ?: doc.getScalar("completed") ?: doc.getScalar("completedDate")
        val cancelledAt = doc.getScalar(fn.cancelled) ?: doc.getScalar("cancelled") ?: doc.getScalar("canceled") ?: doc.getScalar("cancelledDate")

        val rawProjects = (doc.getList(fn.projects) + doc.getList("projects") + doc.getList("project"))
            .mapNotNull { unwrapWikilink(it) }
            .distinct()
        val contexts = (doc.getList(fn.contexts) + doc.getList("contexts"))
            .map { it.removePrefix("@").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val parent = unwrapWikilink(doc.getScalar(fn.parent) ?: doc.getScalar("parent"))
        val dependsOn = (doc.getList(fn.dependsOn) + doc.getList("blockedBy") + doc.getList("dependsOn"))
            .mapNotNull { unwrapWikilink(it) }
            .distinct()
        val tags = (doc.getList(fn.tags) + doc.getList("tags"))
            .map { it.removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        val description = if (fn.description == "__body__") {
            doc.getScalar("description") ?: doc.body.trim().takeIf { it.isNotEmpty() }
        } else {
            doc.getScalar(fn.description) ?: doc.getScalar("description")
        }

        val recurrence = RecurrenceRule.parse(doc.getScalar(fn.recurrence) ?: doc.getScalar("recurrence"))
        val completeInstances = doc.getList(fn.completeInstances).distinct()
        val skippedInstances = doc.getList(fn.skippedInstances).distinct()
        val reminderAt = doc.getScalar("reminder") ?: doc.getList(fn.reminders).firstOrNull()
        val onCompletion = OnCompletionAction.fromString(doc.getScalar(fn.onCompletion))
        val durationMinutes = doc.getScalar(fn.duration)?.toIntOrNull()

        val knownKeys = setOf(
            "type", fn.status, "status", fn.title, "title", fn.due, "due",
            fn.scheduled, "scheduled", fn.start, "start",
            fn.created, "created", "dateCreated", fn.modified, "dateModified",
            fn.completed, "completed", "completedDate", fn.cancelled, "cancelled", "canceled", "cancelledDate",
            fn.projects, "projects", "project", fn.contexts, "contexts",
            fn.parent, "parent", fn.dependsOn, "blockedBy", "dependsOn",
            fn.tags, "tags", fn.description, "description",
            fn.recurrence, "recurrence", fn.recurrenceAnchor,
            fn.completeInstances, fn.skippedInstances,
            fn.reminders, "reminder", fn.userTaskId, fn.onCompletion, fn.duration
        )

        val props = linkedMapOf<String, JsonElement>()
        for (key in doc.allKeys()) {
            if (key !in knownKeys) {
                doc.getJsonValue(key)?.let { props[key] = it }
            }
        }

        val noteProps = linkedMapOf<String, JsonElement>()
        for (key in doc.allKeys()) {
            doc.getJsonValue(key)?.let { noteProps[key] = it }
        }

        return TaskItem(
            id = corpusId,
            stableId = rawStableId,
            title = title,
            status = status,
            priority = priority,
            dueDate = dueDate,
            dueTime = dueTime,
            scheduledDate = scheduledDate,
            scheduledTime = scheduledTime,
            startDate = startDate,
            startTime = startTime,
            createdAt = createdAt,
            modifiedAt = modifiedAt,
            completedAt = completedAt,
            cancelledAt = cancelledAt,
            project = rawProjects.firstOrNull(),
            projects = rawProjects,
            contexts = contexts,
            parent = parent,
            dependsOn = dependsOn,
            onCompletion = onCompletion,
            durationMinutes = durationMinutes,
            tags = tags,
            description = description,
            recurrence = recurrence,
            completeInstances = completeInstances,
            skippedInstances = skippedInstances,
            reminderAt = reminderAt,
            bodyMarkdown = doc.body,
            props = props,
            noteProps = noteProps,
            contentHash = TaskItem.computeContentHash(content),
            source = TaskSource.YamlFile(relativePath)
        )
    }

    fun parseProject(relativePath: String, content: String): ProjectItem? {
        val doc = FrontmatterDocument.parse(content)
        val type = doc.getScalar("type")?.lowercase() ?: return null
        if (type != "project" && type != "area") return null

        val name = relativePath.substringAfterLast('/').removeSuffix(".md")
        val id = doc.getScalar("id")?.takeIf { it.isNotBlank() } ?: generateId("p")
        val status = doc.getScalar("status") ?: "active"
        val colorHex = doc.getScalar("color")?.takeIf { it.isNotBlank() }

        return ProjectItem(
            id = id,
            name = name,
            type = ProjectType.fromYaml(type),
            status = status,
            colorHex = colorHex,
            relativePath = relativePath
        )
    }

    fun createNewTaskContent(
        request: NewTaskRequest,
        now: LocalDateTime = LocalDateTime.now(),
        dialect: VaultDialect = VaultDialect.taskForgeDefaultPreset()
    ): Pair<String, String> {
        val fn = dialect.tasknotes.fieldNames
        val stampId = request.explicitId?.takeIf { it.isNotBlank() }
            ?: if (request.assignId || dialect.newTaskDefaults.stampTaskIds || dialect.presetName == "beautytasks") {
                generateId("t")
            } else {
                null
            }

        val doc = FrontmatterDocument.empty()
        if (dialect.tasknotes.identificationPropertyName == "type" && dialect.tasknotes.identificationPropertyValue == "task") {
            doc.setScalar("type", "task")
        }
        if (stampId != null) {
            doc.setScalar(fn.userTaskId, stampId)
        }
        doc.setScalar(fn.title, FrontmatterDocument.formatScalarIfNeeded(request.title.trim()))
        doc.setScalar(fn.status, dialect.tasknotes.statusWriteValues[request.status] ?: request.status.yamlValue)

        if (!request.dueDate.isNullOrBlank()) {
            val dueValue = if (!request.dueTime.isNullOrBlank()) "${request.dueDate}T${request.dueTime}" else request.dueDate
            doc.setScalar(fn.due, dueValue)
        }
        if (!request.scheduledDate.isNullOrBlank()) {
            val schedVal = if (!request.scheduledTime.isNullOrBlank()) "${request.scheduledDate}T${request.scheduledTime}" else request.scheduledDate
            doc.setScalar(fn.scheduled, schedVal)
        }
        if (!request.startDate.isNullOrBlank()) {
            val startVal = if (!request.startTime.isNullOrBlank()) "${request.startDate}T${request.startTime}" else request.startDate
            doc.setScalar(fn.start, startVal)
        }
        if (request.priority != TaskPriority.NONE) {
            doc.setScalar(fn.priority, request.priority.yamlValue)
        }

        val projects = request.effectiveProjects
        if (projects.isNotEmpty()) {
            if (fn.projects == "project" && projects.size == 1) {
                doc.setScalar(fn.projects, formatWikilink(projects.first()))
            } else {
                doc.setInlineList(fn.projects, projects.map { "[[${unwrapWikilink(it) ?: it}]]" })
            }
        }
        if (request.contexts.isNotEmpty()) {
            doc.setInlineList(fn.contexts, request.contexts.map { it.removePrefix("@") }.distinct())
        }
        if (!request.parent.isNullOrBlank()) {
            doc.setScalar(fn.parent, formatWikilink(request.parent))
        }
        if (request.dependsOn.isNotEmpty()) {
            doc.setInlineList(fn.dependsOn, request.dependsOn.distinct())
        }
        if (request.onCompletion != OnCompletionAction.KEEP) {
            doc.setScalar(fn.onCompletion, request.onCompletion.yamlValue)
        }
        if (request.durationMinutes != null) {
            doc.setScalar(fn.duration, request.durationMinutes.toString())
        }
        if (!request.description.isNullOrBlank()) {
            if (fn.description == "__body__") {
                doc.body = "\n${request.description.trim()}\n"
            } else {
                doc.setScalar(fn.description, FrontmatterDocument.formatScalarIfNeeded(request.description.trim()))
            }
        }
        if (request.recurrence != null) {
            doc.setScalar(fn.recurrence, request.recurrence.toRRule())
        }
        if (!request.reminderAt.isNullOrBlank()) {
            if (fn.reminders == "reminders") {
                doc.setInlineList("reminders", listOf(request.reminderAt))
            } else {
                doc.setScalar(fn.reminders, request.reminderAt)
            }
        }
        if (request.tags.isNotEmpty()) {
            doc.setInlineList(fn.tags, request.tags.map { it.removePrefix("#") }.distinct())
        }
        for ((k, v) in request.props) {
            doc.setJsonValue(k, v)
        }
        if (dialect.newTaskDefaults.includeCreatedDateOnNewTasks) {
            doc.setScalar(fn.created, now.format(TIMESTAMP_FMT))
        }
        if (request.status == TaskStatus.DONE) {
            doc.setScalar(fn.completed, now.format(TIMESTAMP_FMT))
        } else if (request.status == TaskStatus.CANCELLED) {
            doc.setScalar(fn.cancelled, now.format(TIMESTAMP_FMT))
        }

        val rendered = doc.render()
        val returnedId = stampId ?: "tf-${TaskItem.computeContentHash(rendered)}"
        return returnedId to rendered
    }

    fun applyMutation(
        existingContent: String,
        mutation: TaskMutation,
        now: LocalDateTime = LocalDateTime.now(),
        dialect: VaultDialect = VaultDialect.taskForgeDefaultPreset()
    ): String {
        val doc = FrontmatterDocument.parse(existingContent)
        val fn = dialect.tasknotes.fieldNames
        val currentStatus = TaskStatus.fromYaml(doc.getScalar(fn.status) ?: doc.getScalar("status"))

        if (!mutation.setId.isNullOrBlank()) {
            doc.setScalar(fn.userTaskId, mutation.setId)
        } else if (mutation.assignId && doc.getScalar(fn.userTaskId).isNullOrBlank()) {
            doc.setScalar(fn.userTaskId, generateId("t"))
        } else if (dialect.newTaskDefaults.stampTaskIds && doc.getScalar(fn.userTaskId).isNullOrBlank()) {
            doc.setScalar(fn.userTaskId, generateId("t"))
        }

        mutation.title?.let {
            doc.setScalar(fn.title, FrontmatterDocument.formatScalarIfNeeded(it.trim()))
        }

        mutation.status?.let { newStatus ->
            val writeStatus = dialect.tasknotes.statusWriteValues[newStatus] ?: newStatus.yamlValue
            doc.setScalar(fn.status, writeStatus)
            when (newStatus) {
                TaskStatus.DONE -> {
                    if (currentStatus != TaskStatus.DONE || !doc.hasKey(fn.completed)) {
                        doc.setScalar(fn.completed, now.format(TIMESTAMP_FMT))
                    }
                    doc.removeKey(fn.cancelled)
                }
                TaskStatus.CANCELLED -> {
                    if (currentStatus != TaskStatus.CANCELLED || !doc.hasKey(fn.cancelled)) {
                        doc.setScalar(fn.cancelled, now.format(TIMESTAMP_FMT))
                    }
                }
                else -> {
                    doc.removeKey(fn.completed)
                    doc.removeKey(fn.cancelled)
                }
            }
        }

        if (mutation.clearDueDate) {
            doc.removeKey(fn.due)
        } else if (mutation.dueDate != null || mutation.dueTime != null || mutation.clearDueTime) {
            val (existingDate, existingTime) = splitDateAndTime(doc.getScalar(fn.due))
            val targetDate = mutation.dueDate ?: existingDate
            val targetTime = when {
                mutation.clearDueTime -> null
                mutation.dueTime != null -> mutation.dueTime
                else -> existingTime
            }
            if (targetDate != null) {
                val formatted = if (!targetTime.isNullOrBlank()) "${targetDate}T$targetTime" else targetDate
                doc.setScalar(fn.due, formatted)
            }
        }

        if (mutation.clearScheduledDate) {
            doc.removeKey(fn.scheduled)
        } else if (mutation.scheduledDate != null || mutation.scheduledTime != null || mutation.clearScheduledTime) {
            val (existingDate, existingTime) = splitDateAndTime(doc.getScalar(fn.scheduled))
            val targetDate = mutation.scheduledDate ?: existingDate
            val targetTime = when {
                mutation.clearScheduledTime -> null
                mutation.scheduledTime != null -> mutation.scheduledTime
                else -> existingTime
            }
            if (targetDate != null) {
                val formatted = if (!targetTime.isNullOrBlank()) "${targetDate}T$targetTime" else targetDate
                doc.setScalar(fn.scheduled, formatted)
            }
        }

        if (mutation.clearStartDate) {
            doc.removeKey(fn.start)
        } else if (mutation.startDate != null || mutation.startTime != null || mutation.clearStartTime) {
            val (existingDate, existingTime) = splitDateAndTime(doc.getScalar(fn.start))
            val targetDate = mutation.startDate ?: existingDate
            val targetTime = when {
                mutation.clearStartTime -> null
                mutation.startTime != null -> mutation.startTime
                else -> existingTime
            }
            if (targetDate != null) {
                val formatted = if (!targetTime.isNullOrBlank()) "${targetDate}T$targetTime" else targetDate
                doc.setScalar(fn.start, formatted)
            }
        }

        mutation.priority?.let { prio ->
            if (prio == TaskPriority.NONE) {
                doc.removeKey(fn.priority)
            } else {
                doc.setScalar(fn.priority, prio.yamlValue)
            }
        }

        if (mutation.clearProject) {
            doc.removeKey(fn.projects)
            doc.removeKey("project")
            doc.removeKey("projects")
        } else if (mutation.projects != null) {
            val cleaned = mutation.projects.mapNotNull { unwrapWikilink(it) }.distinct()
            if (cleaned.isEmpty()) {
                doc.removeKey(fn.projects)
            } else if (fn.projects == "project" && cleaned.size == 1) {
                doc.setScalar(fn.projects, formatWikilink(cleaned.first()))
            } else {
                doc.setInlineList(fn.projects, cleaned.map { "[[$it]]" })
            }
        } else if (!mutation.project.isNullOrBlank()) {
            if (fn.projects == "project") {
                doc.setScalar(fn.projects, formatWikilink(mutation.project))
            } else {
                doc.setInlineList(fn.projects, listOf("[[${unwrapWikilink(mutation.project) ?: mutation.project}]]"))
            }
        }

        mutation.contexts?.let { ctxs ->
            val cleaned = ctxs.map { it.removePrefix("@").trim() }.filter { it.isNotEmpty() }.distinct()
            if (cleaned.isEmpty()) doc.removeKey(fn.contexts) else doc.setInlineList(fn.contexts, cleaned)
        }

        if (mutation.clearParent) {
            doc.removeKey(fn.parent)
        } else if (!mutation.parent.isNullOrBlank()) {
            doc.setScalar(fn.parent, formatWikilink(mutation.parent))
        }

        mutation.dependsOn?.let { deps ->
            val cleaned = deps.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (cleaned.isEmpty()) doc.removeKey(fn.dependsOn) else doc.setInlineList(fn.dependsOn, cleaned)
        }

        mutation.onCompletion?.let { act ->
            if (act == OnCompletionAction.KEEP) doc.removeKey(fn.onCompletion) else doc.setScalar(fn.onCompletion, act.yamlValue)
        }

        if (mutation.clearDuration) {
            doc.removeKey(fn.duration)
        } else if (mutation.durationMinutes != null) {
            doc.setScalar(fn.duration, mutation.durationMinutes.toString())
        }

        if (mutation.tags != null || mutation.addTags.isNotEmpty() || mutation.removeTags.isNotEmpty()) {
            val baseTags = (mutation.tags ?: doc.getList(fn.tags))
                .map { it.removePrefix("#").trim() }
                .filter { it.isNotEmpty() }
                .toMutableList()
            for (add in mutation.addTags) {
                val c = add.removePrefix("#").trim()
                if (c.isNotEmpty() && baseTags.none { it.equals(c, ignoreCase = true) }) baseTags.add(c)
            }
            val removals = mutation.removeTags.map { it.removePrefix("#").trim().lowercase() }.toSet()
            val finalTags = baseTags.filterNot { it.lowercase() in removals }.distinct()
            if (finalTags.isEmpty()) {
                doc.removeKey(fn.tags)
            } else {
                doc.setInlineList(fn.tags, finalTags)
            }
        }

        if (mutation.clearDescription) {
            if (fn.description != "__body__") doc.removeKey(fn.description)
        } else if (mutation.description != null) {
            if (mutation.description.isBlank()) {
                if (fn.description != "__body__") doc.removeKey(fn.description)
            } else {
                if (fn.description == "__body__") {
                    doc.body = "\n${mutation.description.trim()}\n"
                } else {
                    doc.setScalar(fn.description, FrontmatterDocument.formatScalarIfNeeded(mutation.description.trim()))
                }
            }
        }

        if (mutation.clearRecurrence) {
            doc.removeKey(fn.recurrence)
        } else if (mutation.recurrence != null) {
            doc.setScalar(fn.recurrence, mutation.recurrence.toRRule())
        }

        if (mutation.clearReminderAt) {
            doc.removeKey("reminder")
            doc.removeKey(fn.reminders)
        } else if (!mutation.reminderAt.isNullOrBlank()) {
            if (fn.reminders == "reminders") {
                doc.setInlineList("reminders", listOf(mutation.reminderAt))
            } else {
                doc.setScalar(fn.reminders, mutation.reminderAt)
            }
        }

        mutation.skipOccurrenceDate?.let { skipDate ->
            val current = doc.getList(fn.skippedInstances).toMutableList()
            if (skipDate !in current) current.add(skipDate)
            doc.setInlineList(fn.skippedInstances, current)
        }

        for (k in mutation.clearProps) {
            doc.removeKey(k)
        }
        for ((k, v) in mutation.setProps) {
            doc.setJsonValue(k, v)
        }

        if (!mutation.appendNote.isNullOrBlank()) {
            val trimmedBody = doc.body.trimEnd()
            doc.body = if (trimmedBody.isEmpty()) "\n${mutation.appendNote.trim()}\n" else "$trimmedBody\n\n${mutation.appendNote.trim()}\n"
        }

        if (!mutation.appendLogEntry.isNullOrBlank()) {
            doc.body = appendDetailsLogEntry(doc.body, mutation.appendLogEntry.trim(), now)
        }

        if (doc.hasKey(fn.modified)) {
            doc.setScalar(fn.modified, now.format(TIMESTAMP_FMT))
        }

        return doc.render()
    }

    fun appendDetailsLogEntry(existingBody: String, entryText: String, now: LocalDateTime): String {
        val header = "###### BeautyTasks Details-Logbuch"
        val logBlock = "> [!log] ${now.format(LOG_TIMESTAMP_FMT)}\n> ${entryText.replace("\n", "\n> ")}"
        val trimmedBody = existingBody.trimEnd()
        return when {
            trimmedBody.isEmpty() -> "\n$header\n\n$logBlock\n"
            trimmedBody.contains(header) -> "$trimmedBody\n\n$logBlock\n"
            else -> "$trimmedBody\n\n$header\n\n$logBlock\n"
        }
    }

    fun sanitizeFileName(title: String): String {
        val cleaned = title
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')
        return cleaned.ifEmpty { "Untitled Task" }
    }

    fun generateId(prefix: String): String {
        val ts = System.currentTimeMillis().toString(36)
        val chars = "0123456789abcdefghijklmnopqrstuvwxyz"
        val suffix = buildString {
            repeat(4) {
                append(chars[Random.nextInt(chars.length)])
            }
        }
        return "$prefix-$ts$suffix"
    }

    fun unwrapWikilink(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val match = WIKILINK_REGEX.matchEntire(trimmed)
        return if (match != null) match.groupValues[1].trim() else trimmed
    }

    fun formatWikilink(name: String): String {
        val unwrapped = unwrapWikilink(name) ?: name.trim()
        return "\"[[$unwrapped]]\""
    }

    private fun splitDateAndTime(raw: String?): Pair<String?, String?> {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null to null
        val match = DUE_TIME_REGEX.matchEntire(trimmed)
        return if (match != null) {
            match.groupValues[1] to match.groupValues[2]
        } else {
            trimmed.take(10).takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) } to null
        }
    }
}
