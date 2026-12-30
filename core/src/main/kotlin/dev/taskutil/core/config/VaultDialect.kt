package dev.taskutil.core.config

import dev.taskutil.core.model.InlineFormatStyle
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant

@Serializable
data class YamlNotesFieldNames(
    val status: String = "status",
    val title: String = "title",
    val priority: String = "priority",
    val due: String = "due",
    val scheduled: String = "scheduled",
    val start: String = "start",
    val created: String = "dateCreated",
    val modified: String = "dateModified",
    val completed: String = "completedDate",
    val cancelled: String = "cancelledDate",
    val projects: String = "projects",
    val contexts: String = "contexts",
    val parent: String = "parent",
    val dependsOn: String = "blockedBy",
    val recurrence: String = "recurrence",
    val recurrenceAnchor: String = "recurrence_anchor",
    val completeInstances: String = "complete_instances",
    val skippedInstances: String = "skipped_instances",
    val reminders: String = "reminders",
    val tags: String = "tags",
    val userTaskId: String = "id",
    val onCompletion: String = "onCompletion",
    val duration: String = "duration",
    val description: String = "__body__"
)

@Serializable
data class YamlNotesDialectConfig(
    val enabled: Boolean = true,
    val folder: String = "taskutil",
    val projectsFolder: String? = "taskutil/Projects",
    val archiveFolder: String = "taskutil/Archive",
    val identificationMethod: String = "property",
    val identificationPropertyName: String? = "status",
    val identificationPropertyValue: String? = null,
    val identificationTag: String? = null,
    val parentEncoding: String = "projectsLink",
    val parseBodyInlineTasks: Boolean = false,
    val filenameFormat: String = "title",
    val bodyTemplate: String = "",
    val useBodyTemplate: Boolean = false,
    val fieldNames: YamlNotesFieldNames = YamlNotesFieldNames(),
    val statusWriteValues: Map<TaskStatus, String> = defaultYamlNotesStatusWriteValues(),
    val priorityWriteValues: Map<TaskPriority, String> = defaultPriorityWriteValues()
) {
    companion object {
        fun defaultYamlNotesStatusWriteValues(): Map<TaskStatus, String> = mapOf(
            TaskStatus.TODO to "open",
            TaskStatus.IN_PROGRESS to "in-progress",
            TaskStatus.PLANNED to "planned",
            TaskStatus.ON_HOLD to "on-hold",
            TaskStatus.READY to "ready",
            TaskStatus.BLOCKED to "blocked",
            TaskStatus.DEFERRED to "deferred",
            TaskStatus.SOMEDAY to "someday",
            TaskStatus.DONE to "done",
            TaskStatus.CANCELLED to "cancelled"
        )

        fun legacyStatusWriteValues(): Map<TaskStatus, String> = mapOf(
            TaskStatus.TODO to "todo",
            TaskStatus.IN_PROGRESS to "in_progress",
            TaskStatus.PLANNED to "planned",
            TaskStatus.ON_HOLD to "on_hold",
            TaskStatus.READY to "ready",
            TaskStatus.BLOCKED to "blocked",
            TaskStatus.DEFERRED to "deferred",
            TaskStatus.SOMEDAY to "someday",
            TaskStatus.DONE to "done",
            TaskStatus.CANCELLED to "cancelled"
        )

        fun defaultPriorityWriteValues(): Map<TaskPriority, String> = mapOf(
            TaskPriority.HIGHEST to "highest",
            TaskPriority.HIGH to "high",
            TaskPriority.MEDIUM to "medium",
            TaskPriority.NONE to "none",
            TaskPriority.LOW to "low",
            TaskPriority.LOWEST to "lowest"
        )
    }
}

@Serializable
data class InlineDialectConfig(
    val enabled: Boolean = true,
    val writeFormat: InlineFormatStyle = InlineFormatStyle.BRACKET,
    val closedStatuses: Set<TaskStatus> = setOf(TaskStatus.DONE, TaskStatus.CANCELLED),
    val statusSymbols: Map<TaskStatus, Char> = defaultStatusSymbols(),
    val statusNames: Map<TaskStatus, String> = defaultStatusNames()
) {
    companion object {
        fun defaultStatusSymbols(): Map<TaskStatus, Char> = TaskStatus.entries.associateWith { it.checkboxChar }
        fun defaultStatusNames(): Map<TaskStatus, String> = TaskStatus.entries.associateWith { it.displayName }
    }
}

@Serializable
data class ArchiveDialectConfig(
    val inlineArchiveFile: String = "taskutil/TaskUtil-Archive.md",
    val archiveToSameFile: Boolean = false,
    val archiveSameFileSectionHeader: String = "## Archived",
    val fromSectionPrefix: String = "## From:",
    val yamlNotesArchiveFolder: String = "taskutil/Archive"
)

@Serializable
data class NewTaskDefaultsDialectConfig(
    val includeCreatedDateOnNewTasks: Boolean = true,
    val inlineFile: String = "taskutil/TaskUtil.md",
    val inlineHeader: String? = null,
    val stampTaskIds: Boolean = true,
    val yamlNotesFolder: String = "taskutil",
    val useDailyNote: Boolean = false,
    val useYamlNotesAsDefault: Boolean = true
)

@Serializable
data class VaultDialect(
    val presetName: String = "taskutil",
    val settingsPresentOnDisk: Boolean = false,
    val yamlNotes: YamlNotesDialectConfig = YamlNotesDialectConfig(),
    val inline: InlineDialectConfig = InlineDialectConfig(),
    val archive: ArchiveDialectConfig = ArchiveDialectConfig(),
    val newTaskDefaults: NewTaskDefaultsDialectConfig = NewTaskDefaultsDialectConfig(),
    val dailyNoteFormat: String = "YYYY-MM-DD",
    val meetingNoteFormat: String = "[Meetings/]YYYY-MM-DD {{title}}",
    val completeParentWithLastSubtask: Boolean = true,
    val overdueOnDueDate: Boolean = false,
    val inferTagsFromFrontmatter: Boolean = false,
    val useFilenameAsScheduledDate: Boolean = false,
    val removeScheduledDateOnRecurrence: Boolean = false,
    val hiddenStatuses: Set<TaskStatus> = emptySet(),
    val excludedFolders: List<String> = emptyList(),
    val excludedFilenamePatterns: List<String> = emptyList(),
    val excludedContentStrings: List<String> = emptyList(),
    val requiredTags: List<String> = emptyList()
) {
    fun toDialectJsonObject(generatedAt: String = Instant.now().toString()): JsonObject = buildJsonObject {
        put("app_version", VaultConfigManager.APP_VERSION)
        put("dialect_version", 1)
        put("generated_at", generatedAt)
        putJsonObject("archive") {
            put("archive_same_file_section_header", archive.archiveSameFileSectionHeader)
            put("archive_to_same_file", archive.archiveToSameFile)
            put("from_section_prefix", archive.fromSectionPrefix)
            put("inline_archive_file", archive.inlineArchiveFile)
            put("yaml_archive_folder", archive.yamlNotesArchiveFolder)
        }
        putJsonObject("completion") {
            put("complete_parent_with_last_subtask", completeParentWithLastSubtask)
        }
        putJsonObject("evaluation") {
            put("daily_note_format", dailyNoteFormat)
            put("infer_tags_from_frontmatter", inferTagsFromFrontmatter)
            put("overdue_on_due_date", overdueOnDueDate)
            put("use_filename_as_scheduled_date", useFilenameAsScheduledDate)
        }
        putJsonObject("exclusions") {
            putJsonArray("content_strings") { excludedContentStrings.forEach { add(JsonPrimitive(it)) } }
            putJsonArray("filename_patterns") { excludedFilenamePatterns.forEach { add(JsonPrimitive(it)) } }
            putJsonArray("folders") { excludedFolders.forEach { add(JsonPrimitive(it)) } }
        }
        putJsonArray("global_required_tags") { requiredTags.forEach { add(JsonPrimitive(it)) } }
        putJsonArray("hidden_statuses") { hiddenStatuses.forEach { add(JsonPrimitive(it.yamlValue)) } }
        putJsonObject("inline") {
            putJsonArray("closed_statuses") { inline.closedStatuses.forEach { add(JsonPrimitive(it.yamlValue)) } }
            putJsonObject("bracket_fields") {
                put("cancelled", "cancelled")
                put("completed", "completion")
                put("created", "created")
                put("depends_on", "dependsOn")
                put("due", "due")
                put("duration", "duration")
                put("on_completion", "onCompletion")
                put("priority", "priority")
                put("recurrence", "repeat")
                put("scheduled", "scheduled")
                put("start", "start")
                put("user_task_id", "id")
            }
            put("format", if (inline.writeFormat == InlineFormatStyle.BRACKET) "bracket" else "emoji")
            put("write_format", if (inline.writeFormat == InlineFormatStyle.BRACKET) "bracket" else "emoji")
            putJsonObject("status_names") {
                inline.statusNames.forEach { (s, n) -> put(s.yamlValue, n) }
            }
            putJsonObject("status_symbols") {
                inline.statusSymbols.forEach { (s, ch) -> put(s.yamlValue, ch.toString()) }
            }
        }
        putJsonObject("new_task_defaults") {
            put("include_created_date_on_new_tasks", newTaskDefaults.includeCreatedDateOnNewTasks)
            put("inline_file", newTaskDefaults.inlineFile)
            put("inline_header", newTaskDefaults.inlineHeader?.let { JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
            put("stamp_task_ids", newTaskDefaults.stampTaskIds)
            put("yaml_folder", newTaskDefaults.yamlNotesFolder)
            put("use_daily_note", newTaskDefaults.useDailyNote)
            put("use_yaml_notes_as_default", newTaskDefaults.useYamlNotesAsDefault)
        }
        putJsonObject("yaml_notes") {
            put("enabled", yamlNotes.enabled)
            put("folder", yamlNotes.folder)
            put("archive_folder", yamlNotes.archiveFolder)
            put("filename_format", yamlNotes.filenameFormat)
            put("parent_encoding", yamlNotes.parentEncoding)
            put("parse_body_inline_tasks", yamlNotes.parseBodyInlineTasks)
            put("recurrence_format", "rrule")
            putJsonObject("identification") {
                put("method", yamlNotes.identificationMethod)
                yamlNotes.identificationPropertyName?.let { put("property_name", it) }
                yamlNotes.identificationPropertyValue?.let { put("property_value", it) }
                yamlNotes.identificationTag?.let { put("tag", it) }
            }
            putJsonObject("field_names") {
                val fn = yamlNotes.fieldNames
                put("status", fn.status)
                put("title", fn.title)
                put("due", fn.due)
                put("scheduled", fn.scheduled)
                put("start", fn.start)
                put("created", fn.created)
                put("modified", fn.modified)
                put("completed", fn.completed)
                put("cancelled", fn.cancelled)
                put("projects", fn.projects)
                put("contexts", fn.contexts)
                put("parent", fn.parent)
                put("depends_on", fn.dependsOn)
                put("recurrence", fn.recurrence)
                put("recurrence_anchor", fn.recurrenceAnchor)
                put("complete_instances", fn.completeInstances)
                put("skipped_instances", fn.skippedInstances)
                put("reminders", fn.reminders)
                put("tags", fn.tags)
                put("user_task_id", fn.userTaskId)
                put("description", fn.description)
            }
            putJsonObject("status_write_values") {
                yamlNotes.statusWriteValues.forEach { (status, value) ->
                    put(status.yamlValue, JsonArray(listOf(JsonPrimitive(value))))
                }
            }
        }
    }

    companion object {
        fun taskUtilDefaultPreset(): VaultDialect = VaultDialect(presetName = "taskutil")

        fun legacyPreset(): VaultDialect = VaultDialect(
            presetName = "legacy",
            yamlNotes = YamlNotesDialectConfig(
                enabled = true,
                folder = "Legacy/Items",
                projectsFolder = "Legacy/Projects",
                archiveFolder = "Legacy/Archive",
                identificationMethod = "property",
                identificationPropertyName = "type",
                identificationPropertyValue = "task",
                parentEncoding = "parentField",
                fieldNames = YamlNotesFieldNames(
                    created = "created",
                    completed = "completed",
                    cancelled = "cancelled",
                    projects = "project",
                    description = "description"
                ),
                statusWriteValues = YamlNotesDialectConfig.legacyStatusWriteValues()
            ),
            archive = ArchiveDialectConfig(
                yamlNotesArchiveFolder = "Legacy/Archive"
            ),
            newTaskDefaults = NewTaskDefaultsDialectConfig(
                yamlNotesFolder = "Legacy/Items",
                useYamlNotesAsDefault = true
            )
        )

        fun fromSettings(settings: VaultSettings, settingsPresentOnDisk: Boolean = true): VaultDialect {
            val tn = settings.yamlNotes
            val gen = settings.general
            val ex = settings.exclusions
            val notif = settings.notifications
            val sn = settings.statusNames

            val closed = mutableSetOf(TaskStatus.DONE, TaskStatus.CANCELLED)
            if (sn.customStatusClosedBlocked) closed.add(TaskStatus.BLOCKED)
            if (sn.customStatusClosedDeferred) closed.add(TaskStatus.DEFERRED)
            if (sn.customStatusClosedInProgress) closed.add(TaskStatus.IN_PROGRESS)
            if (sn.customStatusClosedOnHold) closed.add(TaskStatus.ON_HOLD)
            if (sn.customStatusClosedPlanned) closed.add(TaskStatus.PLANNED)
            if (sn.customStatusClosedReady) closed.add(TaskStatus.READY)
            if (sn.customStatusClosedSomeday) closed.add(TaskStatus.SOMEDAY)

            val hidden = mutableSetOf<TaskStatus>()
            if (sn.hiddenStatusBlocked) hidden.add(TaskStatus.BLOCKED)
            if (sn.hiddenStatusCancelled) hidden.add(TaskStatus.CANCELLED)
            if (sn.hiddenStatusDeferred) hidden.add(TaskStatus.DEFERRED)
            if (sn.hiddenStatusInProgress) hidden.add(TaskStatus.IN_PROGRESS)
            if (sn.hiddenStatusOnHold) hidden.add(TaskStatus.ON_HOLD)
            if (sn.hiddenStatusPlanned) hidden.add(TaskStatus.PLANNED)
            if (sn.hiddenStatusReady) hidden.add(TaskStatus.READY)
            if (sn.hiddenStatusSomeday) hidden.add(TaskStatus.SOMEDAY)

            val symbols = InlineDialectConfig.defaultStatusSymbols().toMutableMap()
            sn.customStatusSymbolBlocked?.firstOrNull()?.let { symbols[TaskStatus.BLOCKED] = it }
            sn.customStatusSymbolCancelled?.firstOrNull()?.let { symbols[TaskStatus.CANCELLED] = it }
            sn.customStatusSymbolDeferred?.firstOrNull()?.let { symbols[TaskStatus.DEFERRED] = it }
            sn.customStatusSymbolInProgress?.firstOrNull()?.let { symbols[TaskStatus.IN_PROGRESS] = it }
            sn.customStatusSymbolOnHold?.firstOrNull()?.let { symbols[TaskStatus.ON_HOLD] = it }
            sn.customStatusSymbolPlanned?.firstOrNull()?.let { symbols[TaskStatus.PLANNED] = it }
            sn.customStatusSymbolReady?.firstOrNull()?.let { symbols[TaskStatus.READY] = it }
            sn.customStatusSymbolSomeday?.firstOrNull()?.let { symbols[TaskStatus.SOMEDAY] = it }

            val names = InlineDialectConfig.defaultStatusNames().toMutableMap()
            sn.customStatusNameTodo?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.TODO] = it }
            sn.customStatusNameInProgress?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.IN_PROGRESS] = it }
            sn.customStatusNamePlanned?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.PLANNED] = it }
            sn.customStatusNameOnHold?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.ON_HOLD] = it }
            sn.customStatusNameReady?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.READY] = it }
            sn.customStatusNameBlocked?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.BLOCKED] = it }
            sn.customStatusNameDeferred?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.DEFERRED] = it }
            sn.customStatusNameSomeday?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.SOMEDAY] = it }
            sn.customStatusNameDone?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.DONE] = it }
            sn.customStatusNameCancelled?.takeIf { it.isNotBlank() }?.let { names[TaskStatus.CANCELLED] = it }

            val writeFormat = when (gen.inline_task_format.lowercase()) {
                "obsidiantasks", "emoji" -> InlineFormatStyle.EMOJI
                "bracket" -> if (gen.bracket_write_format.equals("emoji", ignoreCase = true) || gen.bracket_write_format.equals("obsidiantasks", ignoreCase = true)) {
                    InlineFormatStyle.EMOJI
                } else {
                    InlineFormatStyle.BRACKET
                }
                else -> InlineFormatStyle.BRACKET
            }

            val folder = tn.yaml_notes_default_folder ?: "taskutil"
            val isLegacy = folder.startsWith("Legacy", ignoreCase = true) ||
                folder.startsWith("BeautyTasks", ignoreCase = true) ||
                tn.yaml_notes_property_name == "type" && tn.yaml_notes_property_value == "task"

            return VaultDialect(
                presetName = if (isLegacy) "legacy" else "taskutil",
                settingsPresentOnDisk = settingsPresentOnDisk,
                yamlNotes = YamlNotesDialectConfig(
                    enabled = tn.yaml_notes_enabled ?: true,
                    folder = folder,
                    projectsFolder = ex.default_project_folder ?: if (isLegacy) "Legacy/Projects" else "taskutil/Projects",
                    archiveFolder = tn.yaml_notes_archive_folder ?: "taskutil/Archive",
                    identificationMethod = tn.yaml_notes_identification_method ?: "property",
                    identificationPropertyName = tn.yaml_notes_property_name ?: "status",
                    identificationPropertyValue = tn.yaml_notes_property_value,
                    identificationTag = tn.yaml_notes_tag,
                    parentEncoding = tn.task_file_parent_encoding,
                    parseBodyInlineTasks = tn.parse_yaml_notes_body_inline_tasks,
                    filenameFormat = tn.yaml_notes_filename_format ?: "title",
                    bodyTemplate = tn.yaml_notes_body_template ?: "",
                    useBodyTemplate = tn.yaml_notes_use_body_template,
                    fieldNames = YamlNotesFieldNames(
                        status = tn.yaml_notes_field_status ?: "status",
                        title = tn.yaml_notes_field_title ?: "title",
                        priority = tn.yaml_notes_field_priority ?: "priority",
                        due = tn.yaml_notes_field_due ?: "due",
                        scheduled = tn.yaml_notes_field_scheduled ?: "scheduled",
                        created = tn.yaml_notes_field_date_created ?: "dateCreated",
                        modified = tn.yaml_notes_field_date_modified ?: "dateModified",
                        completed = tn.yaml_notes_field_completed_date ?: "completedDate",
                        projects = tn.yaml_notes_field_projects ?: "projects",
                        contexts = tn.yaml_notes_field_contexts ?: "contexts",
                        parent = tn.yaml_notes_field_parent ?: "parent",
                        recurrence = tn.yaml_notes_field_recurrence ?: "recurrence",
                        recurrenceAnchor = tn.yaml_notes_field_recurrence_anchor ?: "recurrence_anchor",
                        completeInstances = tn.yaml_notes_field_complete_instances ?: "complete_instances",
                        reminders = tn.yaml_notes_field_reminders ?: "reminders",
                        description = if (isLegacy) "description" else "__body__"
                    ),
                    statusWriteValues = if (isLegacy) {
                        YamlNotesDialectConfig.legacyStatusWriteValues()
                    } else {
                        YamlNotesDialectConfig.defaultYamlNotesStatusWriteValues()
                    }
                ),
                inline = InlineDialectConfig(
                    enabled = gen.parse_markdown_tasks_enabled,
                    writeFormat = writeFormat,
                    closedStatuses = closed,
                    statusSymbols = symbols,
                    statusNames = names
                ),
                archive = ArchiveDialectConfig(
                    inlineArchiveFile = gen.archived_tasks_file ?: "taskutil/TaskUtil-Archive.md",
                    archiveToSameFile = tn.archive_to_same_file,
                    archiveSameFileSectionHeader = tn.archive_same_file_section_header ?: "## Archived",
                    fromSectionPrefix = tn.archive_from_section_prefix ?: "## From:",
                    yamlNotesArchiveFolder = tn.yaml_notes_archive_folder ?: "taskutil/Archive"
                ),
                newTaskDefaults = NewTaskDefaultsDialectConfig(
                    includeCreatedDateOnNewTasks = settings.taskDefaults.include_created_date_on_new_tasks,
                    inlineFile = ex.new_tasks_file ?: "taskutil/TaskUtil.md",
                    inlineHeader = ex.new_tasks_header,
                    stampTaskIds = gen.stamp_task_ids ?: true,
                    yamlNotesFolder = folder,
                    useDailyNote = notif.use_daily_note_as_default,
                    useYamlNotesAsDefault = tn.use_yaml_notes_as_default ?: true
                ),
                dailyNoteFormat = notif.daily_note_format ?: "YYYY-MM-DD",
                meetingNoteFormat = ex.meeting_note_format,
                completeParentWithLastSubtask = gen.complete_parent_with_last_subtask,
                overdueOnDueDate = gen.tasks_overdue_on_due_date,
                inferTagsFromFrontmatter = gen.infer_tags_from_frontmatter,
                useFilenameAsScheduledDate = notif.use_filename_as_scheduled_date,
                removeScheduledDateOnRecurrence = gen.remove_scheduled_date_on_recurrence,
                hiddenStatuses = hidden,
                excludedFolders = ex.excluded_folders,
                excludedFilenamePatterns = ex.excluded_filename_patterns,
                excludedContentStrings = ex.excluded_content_strings,
                requiredTags = ex.required_tags
            )
        }
    }
}
