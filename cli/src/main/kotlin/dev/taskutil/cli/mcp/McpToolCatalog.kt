package dev.taskutil.cli.mcp

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object McpToolCatalog {

    private data class PropSpec(
        val type: String?,
        val description: String,
        val itemsType: String? = null
    )

    fun toolDefinitions(): JsonArray = buildJsonArray {
        // 1-2: create
        add(tool("add_task", "Create one task (typed props, placement, recurrence, space defaults).", mapOf(
            "title" to s("Task title"),
            "quickExpression" to s("Quick-capture shorthand (optional)"),
            "status" to s("Canonical status (todo|in_progress|planned|on_hold|ready|blocked|deferred|someday|done|cancelled)"),
            "priority" to s("Priority (highest|high|medium|none|low|lowest)"),
            "due" to s("YYYY-MM-DD"),
            "scheduled" to s("YYYY-MM-DD"),
            "start" to s("YYYY-MM-DD"),
            "project" to s("Project name"),
            "projects" to arr("Project names"),
            "contexts" to arr("Context names"),
            "tags" to arr("Tags"),
            "parent" to s("Parent task title or id"),
            "depends_on" to arr("Dependency task ids"),
            "on_completion" to s("keep|archive|delete"),
            "duration" to i("Estimated duration in minutes"),
            "recurrence" to s("RRULE or 'every week'"),
            "reminder" to s("YYYY-MM-DDTHH:mm"),
            "description" to s("Task description"),
            "props" to obj("Typed custom properties"),
            "assign_id" to b("Mint a durable stable_id"),
            "id" to s("Explicit stable_id"),
            "upsert" to b("Update existing task if id matches"),
            "space" to s("Space id or slug for add_recipe defaults"),
            "inlineFile" to s("Relative path to inline Markdown file"),
            "file" to s("Alias of inlineFile")
        )))
        add(tool("bulk_add_tasks", "Create many tasks in one call (best-effort per item).", mapOf(
            "items" to arr("Array of add_task argument objects", itemsType = "object")
        ), listOf("items")))

        // 3-5: read
        add(tool("query_tasks", "Search/filter tasks with TaskUtil Query DSL and/or Space; sorted + paginated.", mapOf(
            "query" to s("TaskUtil query grammar expression (e.g. 'status:!done due:<next7d')"),
            "space" to s("Space id or slug"),
            "quick_filters" to arr("Quick filter group ids"),
            "sort" to s("due|priority|created"),
            "limit" to i("Max tasks to return"),
            "offset" to i("Pagination offset"),
            "include_body" to b("Include bodyMarkdown in results")
        )))
        add(tool("get_task", "Fetch one task by id or stable_id (+ content_hash for if_hash edits).", mapOf(
            "id" to s("Task id, stable_id, or unique prefix")
        ), listOf("id")))
        add(tool("get_tasks", "Fetch many tasks by ids in one call (best-effort per id).", mapOf(
            "ids" to arr("List of task ids or stable_ids")
        ), listOf("ids")))

        // 6-7: edit
        add(tool("update_task", "Edit fields, set/clear props, set/clear parent, skip occurrence, or append log.", mapOf(
            "id" to s("Task id, stable_id, or unique prefix"),
            "if_hash" to s("Optimistic concurrency content_hash from get_task"),
            "title" to s("New title"),
            "status" to s("Canonical status"),
            "priority" to s("Priority"),
            "due" to s("YYYY-MM-DD or 'clear'"),
            "scheduled" to s("YYYY-MM-DD or 'clear'"),
            "start" to s("YYYY-MM-DD or 'clear'"),
            "project" to s("Project name or 'clear'"),
            "projects" to arr("Project list"),
            "contexts" to arr("Context list"),
            "parent" to s("Parent task or 'clear'"),
            "set_parent" to s("Set parent task"),
            "clear_parent" to b("Clear parent task"),
            "depends_on" to arr("Dependency ids"),
            "on_completion" to s("keep|archive|delete"),
            "duration" to i("Duration in minutes"),
            "tags" to arr("Replace tags"),
            "add_tags" to arr("Add tags"),
            "remove_tags" to arr("Remove tags"),
            "recurrence" to s("RRULE or 'clear'"),
            "reminder" to s("YYYY-MM-DDTHH:mm or 'clear'"),
            "description" to s("Description"),
            "append_note" to s("Append text to task body"),
            "logEntry" to s("Append Legacy log entry"),
            "set_props" to obj("Typed custom properties to set"),
            "clear_props" to arr("Custom property keys to remove"),
            "skip_occurrence" to s("YYYY-MM-DD occurrence to skip"),
            "assign_id" to b("Mint stable_id if missing"),
            "set_id" to s("Set explicit stable_id")
        ), listOf("id")))
        add(tool("bulk_update_tasks", "Apply one field patch to many tasks.", mapOf(
            "ids" to arr("Explicit task ids"),
            "query" to s("Query DSL selector"),
            "patch" to obj("update_task fields to apply"),
            "dry_run" to b("Preview matched_count and matched_ids without writing"),
            "acknowledge_count" to i("Exact count guard for query commits"),
            "acknowledge_ids" to arr("Exact ids guard for query commits")
        ), listOf("patch")))

        // 8-12: lifecycle
        add(tool("complete_task", "Mark done; advances recurrence, runs onCompletion, flags was_dependency_blocked.", mapOf(
            "id" to s("Task id or stable_id")
        ), listOf("id")))
        add(tool("bulk_complete_tasks", "Complete many tasks.", mapOf(
            "ids" to arr("Explicit task ids"),
            "query" to s("Query DSL selector"),
            "dry_run" to b("Preview without writing"),
            "acknowledge_count" to i("Exact count guard"),
            "acknowledge_ids" to arr("Exact ids guard")
        )))
        add(tool("archive_task", "Move a task to the configured archive target.", mapOf(
            "id" to s("Task id or stable_id")
        ), listOf("id")))
        add(tool("delete_task", "Delete one task (requires confirm_title).", mapOf(
            "id" to s("Task id or stable_id"),
            "confirm_title" to s("Exact task title confirmation")
        ), listOf("id", "confirm_title")))
        add(tool("bulk_delete_tasks", "Delete many tasks (requires acknowledge=true).", mapOf(
            "ids" to arr("Explicit task ids"),
            "query" to s("Query DSL selector"),
            "dry_run" to b("Preview without writing"),
            "acknowledge" to b("Must be true to commit deletion"),
            "acknowledge_count" to i("Exact count guard"),
            "acknowledge_ids" to arr("Exact ids guard")
        )))

        // 13-16: task & note structure
        add(tool("move_task", "Move a task to another file or folder/section.", mapOf(
            "id" to s("Task id or stable_id"),
            "target_path" to s("Destination .md file or folder"),
            "section" to s("Optional heading for inline tasks")
        ), listOf("id", "target_path")))
        add(tool("bulk_move_tasks", "Move many tasks.", mapOf(
            "ids" to arr("Explicit task ids"),
            "query" to s("Query DSL selector"),
            "target_path" to s("Destination .md file or folder"),
            "section" to s("Optional heading"),
            "dry_run" to b("Preview without writing"),
            "acknowledge_count" to i("Exact count guard"),
            "acknowledge_ids" to arr("Exact ids guard")
        ), listOf("target_path")))
        add(tool("move_note", "Rename/move any markdown note and rewrite vault wikilinks.", mapOf(
            "path" to s("Current vault-relative path"),
            "dest" to s("New vault-relative path")
        ), listOf("path", "dest")))
        add(tool("delete_note", "Move note to .trash/ and unlink references (requires confirm_title).", mapOf(
            "path" to s("Vault-relative note path"),
            "confirm_title" to s("Exact note title confirmation")
        ), listOf("path", "confirm_title")))

        // 17-22: notes & meetings
        add(tool("create_note", "Create a note; daily=true appends to today's daily note.", mapOf(
            "title" to s("Note title"),
            "content" to s("Markdown body"),
            "folder" to s("Target folder"),
            "daily" to b("Append to today's daily note")
        )))
        add(tool("read_note", "Read a note's body as addressable blocks + whole-file content_digest.", mapOf(
            "path" to s("Vault-relative note path")
        ), listOf("path")))
        add(tool("list_meeting_notes", "List meeting notes by series/date with optional open action items.", mapOf(
            "series" to s("event_series key"),
            "from" to s("YYYY-MM-DD"),
            "to" to s("YYYY-MM-DD"),
            "open_items" to b("Include action items"),
            "include_closed" to b("Include closed action items")
        )))
        add(tool("patch_note_block", "Edit one note block by stable_id, conflict-checked against expected_digest.", mapOf(
            "path" to s("Vault-relative note path"),
            "block_id" to s("Block stable_id"),
            "op" to s("replace|insert|delete|split|merge|indent|outdent"),
            "new_raw" to s("New markdown text (for replace/insert)"),
            "position" to s("before|after|child_of (for insert)"),
            "offset" to i("Character offset (for split)"),
            "second_id" to s("Second block id (for merge)"),
            "expected_digest" to s("content_digest from read_note"),
            "on_conflict" to s("reject|allow_untouched_block"),
            "dry_run" to b("Preview without writing")
        ), listOf("path", "block_id", "op", "expected_digest")))
        add(tool("update_note", "Replace a note's whole content, digest-guarded.", mapOf(
            "path" to s("Vault-relative note path"),
            "content" to s("Full markdown content"),
            "expected_digest" to s("content_digest from read_note"),
            "dry_run" to b("Preview without writing")
        ), listOf("path", "content", "expected_digest")))
        add(tool("patch_note_frontmatter", "Set/remove one frontmatter key, digest-guarded.", mapOf(
            "path" to s("Vault-relative note path"),
            "key" to s("Frontmatter key"),
            "value" to any("Value (JSON string, number, boolean, or array)"),
            "remove" to b("Remove key instead of setting"),
            "expected_digest" to s("content_digest from read_note"),
            "dry_run" to b("Preview without writing")
        ), listOf("path", "key", "expected_digest")))

        // 23-26: convert & hierarchy
        add(tool("convert_task", "Convert inline task line <-> YamlNotes YAML file.", mapOf(
            "id" to s("Task id or stable_id"),
            "dry_run" to b("Check conversion safety without writing")
        ), listOf("id")))
        add(tool("bulk_convert_tasks", "Convert many tasks between inline and YamlNotes.", mapOf(
            "ids" to arr("Explicit task ids"),
            "query" to s("Query DSL selector"),
            "dry_run" to b("Preview without writing"),
            "acknowledge_count" to i("Exact count guard"),
            "acknowledge_ids" to arr("Exact ids guard")
        )))
        add(tool("outdent_task", "Promote a task one hierarchy level.", mapOf(
            "id" to s("Task id or stable_id")
        ), listOf("id")))
        add(tool("bulk_reparent_tasks", "Reparent or promote many tasks.", mapOf(
            "ids" to arr("Explicit task ids"),
            "query" to s("Query DSL selector"),
            "parent" to s("New parent title/id or 'clear'"),
            "dry_run" to b("Preview without writing"),
            "acknowledge_count" to i("Exact count guard"),
            "acknowledge_ids" to arr("Exact ids guard")
        )))

        // 27-35: utility & properties
        add(tool("lint_task", "Validate candidate inline task lines against this vault's dialect.", mapOf(
            "lines" to arr("Markdown task lines to validate")
        ), listOf("lines")))
        add(tool("normalize_references", "Convert link-valued dependsOn references to stable task ids.", mapOf(
            "dry_run" to b("Preview count without writing")
        )))
        add(tool("doctor", "Report vault health (quarantine status, dialect, dangling links).", emptyMap()))
        add(tool("list_spaces", "Enumerate saved spaces (+ optional membership counts).", mapOf(
            "include_counts" to b("Include matching task counts per space")
        )))
        add(tool("get_dialect", "Read this vault's resolved write dialect and valid status/priority values.", emptyMap()))
        add(tool("list_properties", "List custom property definitions.", emptyMap()))
        add(tool("set_property", "Define or update a custom property.", mapOf(
            "key" to s("Property key"),
            "type" to s("text|number|boolean|date|list"),
            "options" to arr("Allowed options"),
            "scope" to s("all|yaml|inline")
        ), listOf("key")))
        add(tool("move_property", "Reorder a custom property before or after another.", mapOf(
            "key" to s("Property key"),
            "before" to s("Target key to place before"),
            "after" to s("Target key to place after")
        ), listOf("key")))
        add(tool("delete_property", "Delete a custom property definition (task values are kept).", mapOf(
            "key" to s("Property key")
        ), listOf("key")))

        // 36-47: spaces CRUD
        add(tool("get_space", "Read one space document or list all space documents.", mapOf(
            "id" to s("Space id or slug (optional)")
        )))
        add(tool("set_space", "Create or update a space.", mapOf(
            "id" to s("Space id"),
            "slug" to s("Space slug"),
            "name" to s("Display name"),
            "icon" to s("Icon name"),
            "color" to i("ARGB integer color"),
            "hidden" to b("Hide space from sidebar")
        ), listOf("name")))
        add(tool("move_space", "Reorder a space before or after another.", mapOf(
            "id" to s("Space id or slug"),
            "before" to s("Target space id/slug"),
            "after" to s("Target space id/slug")
        ), listOf("id")))
        add(tool("delete_space", "Delete a space and record deletion tombstone.", mapOf(
            "id" to s("Space id or slug")
        ), listOf("id")))
        add(tool("validate_space", "Validate a space JSON document.", mapOf(
            "space" to obj("Space document JSON")
        ), listOf("space")))
        add(tool("set_section", "Add or update a section within a space.", mapOf(
            "space_id" to s("Space id or slug"),
            "section_id" to s("Section id"),
            "kind" to s("taskQuery|eventQuery|noteQuery"),
            "group_by" to s("none|status|happensDate|cancelledDate"),
            "kanban_mode" to b("Render as Kanban board")
        ), listOf("space_id", "section_id")))
        add(tool("move_section", "Reorder a section within a space.", mapOf(
            "space_id" to s("Space id or slug"),
            "section_id" to s("Section id"),
            "before" to s("Target section id"),
            "after" to s("Target section id")
        ), listOf("space_id", "section_id")))
        add(tool("delete_section", "Remove a section from a space.", mapOf(
            "space_id" to s("Space id or slug"),
            "section_id" to s("Section id")
        ), listOf("space_id", "section_id")))
        add(tool("set_space_defaults", "Set default tags/projects/contexts for a space.", mapOf(
            "space_id" to s("Space id or slug"),
            "default_tags" to arr("Default tags"),
            "default_projects" to arr("Default projects"),
            "default_contexts" to arr("Default contexts")
        ), listOf("space_id")))
        add(tool("set_quick_filter", "Add or update a quick filter chip on a space.", mapOf(
            "space_id" to s("Space id or slug"),
            "filter_id" to s("Quick filter id"),
            "name" to s("Chip label"),
            "conditions" to arr("Filter conditions", itemsType = "object")
        ), listOf("space_id", "filter_id", "name")))
        add(tool("move_quick_filter", "Reorder a quick filter chip within a space.", mapOf(
            "space_id" to s("Space id or slug"),
            "filter_id" to s("Quick filter id"),
            "before" to s("Target filter id"),
            "after" to s("Target filter id")
        ), listOf("space_id", "filter_id")))
        add(tool("delete_quick_filter", "Remove a quick filter chip from a space.", mapOf(
            "space_id" to s("Space id or slug"),
            "filter_id" to s("Quick filter id")
        ), listOf("space_id", "filter_id")))

        // 48 + convenience aliases
        add(tool("init_vault_settings", "Initialize taskutil/Settings/ in the vault (settings.json, spaces/, dialect.json, agents.md).", mapOf(
            "preset" to s("auto|taskutil|legacy")
        )))
        add(tool("list_tasks", "List and filter tasks (convenience wrapper around query_tasks).", mapOf(
            "view" to s("today|overdue|upcoming|inbox|all"),
            "status" to s("Canonical status"),
            "project" to s("Project name"),
            "tag" to s("Tag"),
            "search" to s("Search text"),
            "includeCompleted" to b("Include done/cancelled tasks")
        )))
        add(tool("create_task", "Create a new task (alias of add_task).", mapOf(
            "title" to s("Task title"),
            "quickExpression" to s("Quick-capture shorthand"),
            "due" to s("YYYY-MM-DD"),
            "scheduled" to s("YYYY-MM-DD"),
            "priority" to s("Priority"),
            "project" to s("Project name"),
            "parent" to s("Parent task"),
            "recurrence" to s("RRULE or phrase"),
            "reminder" to s("YYYY-MM-DDTHH:mm"),
            "description" to s("Description"),
            "inlineFile" to s("Relative .md path")
        )))
        add(tool("list_projects", "List Legacy projects and areas with hex colors.", emptyMap()))
        add(tool("get_calendar_agenda", "Get tasks grouped by day for a date range.", mapOf(
            "startDate" to s("YYYY-MM-DD"),
            "endDate" to s("YYYY-MM-DD")
        )))
        add(tool("get_kanban", "Get Kanban board columns grouped by status or project.", mapOf(
            "groupBy" to s("status|project"),
            "project" to s("Project filter")
        )))
    }

    private fun s(desc: String) = PropSpec("string", desc)
    private fun b(desc: String) = PropSpec("boolean", desc)
    private fun i(desc: String) = PropSpec("integer", desc)
    private fun arr(desc: String, itemsType: String = "string") = PropSpec("array", desc, itemsType = itemsType)
    private fun obj(desc: String) = PropSpec("object", desc)
    private fun any(desc: String) = PropSpec(null, desc)

    private fun tool(
        name: String,
        description: String,
        props: Map<String, PropSpec>,
        required: List<String> = emptyList()
    ): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        putJsonObject("inputSchema") {
            put("type", "object")
            putJsonObject("properties") {
                for ((k, spec) in props) {
                    putJsonObject(k) {
                        spec.type?.let { put("type", it) }
                        if (spec.itemsType != null) {
                            putJsonObject("items") { put("type", spec.itemsType) }
                        }
                        put("description", spec.description)
                    }
                }
            }
            if (required.isNotEmpty()) {
                putJsonArray("required") {
                    required.forEach { add(JsonPrimitive(it)) }
                }
            }
        }
    }
}
