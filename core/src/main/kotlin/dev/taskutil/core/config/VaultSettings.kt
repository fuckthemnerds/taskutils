package dev.taskutil.core.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.time.Instant

@Serializable
data class AgentContractSettings(
    val agent_files_generate_enabled: Boolean = true
)

@Serializable
data class ExclusionsSettings(
    val attachments_folder: String? = null,
    val daily_note_template_path: String? = null,
    val default_project_folder: String? = "taskutil/Projects",
    val excluded_content_strings: List<String> = emptyList(),
    val excluded_filename_patterns: List<String> = emptyList(),
    val excluded_folders: List<String> = emptyList(),
    val file_watching_enabled: Boolean = true,
    val meeting_note_attendees_only: Boolean = true,
    val meeting_note_banner: Boolean = true,
    val meeting_note_format: String = "[Meetings/]YYYY-MM-DD {{title}}",
    val meeting_note_template_path: String? = null,
    val new_notes_folder: String? = null,
    val new_tasks_file: String? = "taskutil/TaskUtil.md",
    val new_tasks_header: String? = null,
    val prefer_shortest_wikilink_path: Boolean = true,
    val required_tags: List<String> = emptyList()
)

@Serializable
data class GeneralSettings(
    val allow_editing_task_timestamps: Boolean = false,
    val archived_tasks_file: String? = "taskutil/TaskUtil-Archive.md",
    val complete_parent_with_last_subtask: Boolean = true,
    val default_quick_add_list_id: String? = null,
    val first_day_of_week: Int = 0,
    val first_day_of_week_automatic: Boolean = true,
    val infer_tags_from_frontmatter: Boolean = false,
    val inline_task_format: String = "bracket",
    val new_task_opens_in: String = "quickComposer",
    val parse_markdown_tasks_enabled: Boolean = true,
    val prompt_editor_sync: Boolean = false,
    val quick_add_default_date_type: String = "due",
    val recurrence_on_next_line: Boolean = false,
    val remove_scheduled_date_on_recurrence: Boolean = false,
    val stamp_on_order: Boolean? = null,
    val stamp_task_ids: Boolean? = true,
    val bracket_write_format: String = "bracket",
    val tasks_overdue_on_due_date: Boolean = false,
    val use_24_hour_format: Boolean = false,
    val use_24_hour_format_automatic: Boolean = true,
    val use_quick_add_dialog: Boolean = true
)

@Serializable
data class NotificationsSettings(
    val badge_count_list_id: String? = null,
    val badge_count_section_ids: String? = null,
    val daily_note_format: String? = "YYYY-MM-DD",
    val daily_notes_enabled: Boolean = true,
    val use_daily_note_as_default: Boolean = false,
    val use_filename_as_scheduled_date: Boolean = false
)

@Serializable
data class StatusNamesSettings(
    val customStatusClosedBlocked: Boolean = false,
    val customStatusClosedDeferred: Boolean = false,
    val customStatusClosedInProgress: Boolean = false,
    val customStatusClosedOnHold: Boolean = false,
    val customStatusClosedPlanned: Boolean = false,
    val customStatusClosedReady: Boolean = false,
    val customStatusClosedSomeday: Boolean = false,
    val customStatusNameBlocked: String? = null,
    val customStatusNameCancelled: String? = null,
    val customStatusNameDeferred: String? = null,
    val customStatusNameDone: String? = null,
    val customStatusNameInProgress: String? = null,
    val customStatusNameOnHold: String? = null,
    val customStatusNamePlanned: String? = null,
    val customStatusNameReady: String? = null,
    val customStatusNameSomeday: String? = null,
    val customStatusNameTodo: String? = null,
    val customStatusSymbolBlocked: String? = null,
    val customStatusSymbolCancelled: String? = null,
    val customStatusSymbolDeferred: String? = null,
    val customStatusSymbolInProgress: String? = null,
    val customStatusSymbolOnHold: String? = null,
    val customStatusSymbolPlanned: String? = null,
    val customStatusSymbolReady: String? = null,
    val customStatusSymbolSomeday: String? = null,
    val hiddenStatusBlocked: Boolean = false,
    val hiddenStatusCancelled: Boolean = false,
    val hiddenStatusDeferred: Boolean = false,
    val hiddenStatusInProgress: Boolean = false,
    val hiddenStatusOnHold: Boolean = false,
    val hiddenStatusPlanned: Boolean = false,
    val hiddenStatusReady: Boolean = false,
    val hiddenStatusSomeday: Boolean = false
)

@Serializable
data class PriorityNamesSettings(
    val customPriorityNameHigh: String? = null,
    val customPriorityNameHighest: String? = null,
    val customPriorityNameLow: String? = null,
    val customPriorityNameLowest: String? = null,
    val customPriorityNameMedium: String? = null,
    val customPriorityNameNone: String? = null,
    val hiddenPriorityHigh: Boolean = false,
    val hiddenPriorityHighest: Boolean = false,
    val hiddenPriorityLow: Boolean = false,
    val hiddenPriorityLowest: Boolean = false,
    val hiddenPriorityMedium: Boolean = false,
    val nonePrioritySortAfterMedium: Boolean = false
)

@Serializable
data class TaskDefaultsSettings(
    val default_additional_properties: Map<String, JsonElement> = emptyMap(),
    val default_contexts: List<String> = emptyList(),
    val default_due_date_days_offset: Int? = null,
    val default_due_date_specific_date: String? = null,
    val default_due_date_type: String = "none",
    val default_due_time_hour: Int? = null,
    val default_due_time_minute: Int? = null,
    val default_new_task_tags: List<String> = emptyList(),
    val default_on_completion: String = "keep",
    val default_priority: String? = null,
    val default_projects: List<String> = emptyList(),
    val default_status: String? = null,
    val include_created_date_on_new_tasks: Boolean = true,
    val inherit_parent_dates_on_subtasks: Boolean = false,
    val inherit_parent_fields_on_subtasks: Boolean = true
)

@Serializable
data class YamlNotesSettings(
    val archive_from_section_prefix: String? = "## From:",
    val archive_same_file_section_header: String? = "## Archived",
    val archive_to_same_file: Boolean = false,
    val parse_yaml_notes_body_inline_tasks: Boolean = false,
    val task_file_parent_encoding: String = "projectsLink",
    val yaml_notes_archive_folder: String? = "taskutil/Archive",
    val yaml_notes_body_template: String? = "",
    val yaml_notes_custom_filename_template: String? = "{title}",
    val yaml_notes_default_folder: String? = "taskutil",
    val yaml_notes_enabled: Boolean? = true,
    val yaml_notes_field_complete_instances: String? = "complete_instances",
    val yaml_notes_field_completed_date: String? = "completedDate",
    val yaml_notes_field_contexts: String? = "contexts",
    val yaml_notes_field_date_created: String? = "dateCreated",
    val yaml_notes_field_date_modified: String? = "dateModified",
    val yaml_notes_field_due: String? = "due",
    val yaml_notes_field_parent: String? = "parent",
    val yaml_notes_field_priority: String? = "priority",
    val yaml_notes_field_projects: String? = "projects",
    val yaml_notes_field_recurrence: String? = "recurrence",
    val yaml_notes_field_recurrence_anchor: String? = "recurrence_anchor",
    val yaml_notes_field_reminders: String? = "reminders",
    val yaml_notes_field_scheduled: String? = "scheduled",
    val yaml_notes_field_status: String? = "status",
    val yaml_notes_field_title: String? = "title",
    val yaml_notes_filename_format: String? = "title",
    val yaml_notes_identification_method: String? = "property",
    val yaml_notes_maintain_due_date_offset: Boolean = true,
    val yaml_notes_property_name: String? = null,
    val yaml_notes_property_value: String? = null,
    val yaml_notes_tag: String? = null,
    val yaml_notes_use_body_template: Boolean = false,
    val use_yaml_notes_as_default: Boolean? = true
)

@Serializable
data class CustomPropertyDef(
    val key: String,
    val type: String = "text",
    val options: List<String> = emptyList(),
    val scope: String = "all",
    val order: Int = 0
)

@Serializable
data class VaultSettings(
    @SerialName("\$schema")
    val schemaRef: String? = "./settings.schema.json",
    val schemaVersion: Int = 1,
    val compatVersion: Int = 1,
    val updatedAt: String = Instant.now().toString(),
    val clientId: String? = null,
    val agentContract: AgentContractSettings = AgentContractSettings(),
    val exclusions: ExclusionsSettings = ExclusionsSettings(),
    val general: GeneralSettings = GeneralSettings(),
    val notifications: NotificationsSettings = NotificationsSettings(),
    val priorityNames: PriorityNamesSettings = PriorityNamesSettings(),
    val statusNames: StatusNamesSettings = StatusNamesSettings(),
    val taskDefaults: TaskDefaultsSettings = TaskDefaultsSettings(),
    val yamlNotes: YamlNotesSettings = YamlNotesSettings(),
    @Transient
    val rawObject: JsonObject? = null
)

object VaultSettingsCodec {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun decode(rawJson: String): VaultSettings {
        val parsed = json.parseToJsonElement(rawJson).jsonObject
        val obj = normalizeLegacyKeys(parsed)
        val decoded = json.decodeFromJsonElement<VaultSettings>(obj)
        return decoded.copy(rawObject = obj)
    }

    // Accept pre-rename settings.json keys silently (not documented).
    private fun normalizeLegacyKeys(obj: JsonObject): JsonObject {
        val out = obj.toMutableMap()
        val yamlKey = when {
            out.containsKey("taskNotes") -> "taskNotes"
            out.containsKey("yamlNotes") -> "yamlNotes"
            else -> null
        }
        if (yamlKey != null) {
            val section = out.remove(yamlKey)!!.jsonObject.toMutableMap()
            for ((k, v) in section.toMap()) {
                if (k.startsWith("task_notes_")) section["yaml_notes_" + k.removePrefix("task_notes_")] = v
            }
            section.keys.filter { it.startsWith("task_notes_") }.forEach { section.remove(it) }
            out["yamlNotes"] = JsonObject(section)
        }
        val general = out["general"]?.jsonObject?.toMutableMap()
        if (general != null) {
            general.remove("taskgenius_write_format")?.let { general["bracket_write_format"] = it }
            general.remove("prompt_obsidian_sync")?.let { general["prompt_editor_sync"] = it }
            out["general"] = JsonObject(general)
        }
        return JsonObject(out)
    }

    fun encode(settings: VaultSettings): String {
        val base = settings.rawObject?.toMutableMap() ?: mutableMapOf()
        val typedObj = json.encodeToJsonElement(settings.copy(rawObject = null)).jsonObject
        for ((k, v) in typedObj) {
            base[k] = v
        }
        base["updatedAt"] = JsonPrimitive(settings.updatedAt)
        return json.encodeToString(JsonObject(base))
    }

    fun legacySettings(): VaultSettings = VaultSettings(
        general = GeneralSettings(inline_task_format = "bracket"),
        yamlNotes = YamlNotesSettings(
            yaml_notes_default_folder = "Legacy/Items",
            yaml_notes_archive_folder = "Legacy/Archive",
            yaml_notes_enabled = true,
            yaml_notes_field_completed_date = "completed",
            yaml_notes_field_date_created = "created",
            yaml_notes_field_projects = "project",
            yaml_notes_identification_method = "property",
            yaml_notes_property_name = "type",
            yaml_notes_property_value = "task",
            task_file_parent_encoding = "parentField",
            use_yaml_notes_as_default = true
        ),
        exclusions = ExclusionsSettings(
            default_project_folder = "Legacy/Projects",
            new_tasks_file = "taskutil/TaskUtil.md"
        )
    )
}
