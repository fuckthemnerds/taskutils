package dev.taskforge.cli.mcp

import dev.taskforge.core.config.CustomPropertyDef
import dev.taskforge.core.config.FilterCondition
import dev.taskforge.core.config.FilterGroup
import dev.taskforge.core.config.QuickFilterGroup
import dev.taskforge.core.config.SpaceDefinition
import dev.taskforge.core.config.SpaceSection
import dev.taskforge.core.config.VaultSettingsCodec
import dev.taskforge.core.model.ErrorCode
import dev.taskforge.core.model.KanbanGroupBy
import dev.taskforge.core.model.NewTaskRequest
import dev.taskforge.core.model.OnCompletionAction
import dev.taskforge.core.model.RecurrenceRule
import dev.taskforge.core.model.SmartView
import dev.taskforge.core.model.TaskFilter
import dev.taskforge.core.model.TaskForgeException
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.model.TaskMutation
import dev.taskforge.core.model.TaskPriority
import dev.taskforge.core.model.TaskStatus
import dev.taskforge.core.parser.QuickCaptureParser
import dev.taskforge.core.service.BulkOutcomeItem
import dev.taskforge.core.service.VaultTaskService
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.time.LocalDate

class McpServer(
    private val service: VaultTaskService,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) {
    fun runStdio(input: InputStream = System.`in`, output: OutputStream = System.out) {
        val reader = BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8))
        val writer = BufferedWriter(OutputStreamWriter(output, StandardCharsets.UTF_8))

        while (true) {
            val line = reader.readLine() ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val response = handleLine(trimmed)
            if (response != null) {
                writer.write(response)
                writer.newLine()
                writer.flush()
            }
        }
    }

    fun handleLine(rawJson: String): String? {
        val requestObj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return encodeError(JsonNull, -32700, "Parse error")

        val idElement = requestObj["id"]
        val method = requestObj["method"]?.jsonPrimitive?.contentOrNull
            ?: return if (idElement != null) encodeError(idElement, -32600, "Invalid Request: missing method") else null

        val params = requestObj["params"] as? JsonObject ?: buildJsonObject {}

        if (idElement == null || idElement is JsonNull) {
            return null
        }

        return try {
            val result = runBlocking { dispatch(method, params) }
            val responseObj = buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", idElement)
                put("result", result)
            }
            json.encodeToString(responseObj)
        } catch (e: TaskForgeException) {
            encodeError(idElement, -32000, "${e.code.wireCode}: ${e.message}")
        } catch (e: IllegalArgumentException) {
            encodeError(idElement, -32602, e.message ?: "Invalid params")
        } catch (e: Exception) {
            encodeError(idElement, -32603, e.message ?: "Internal error")
        }
    }

    private suspend fun dispatch(method: String, params: JsonObject): JsonElement {
        return when (method) {
            "initialize" -> buildJsonObject {
                put("protocolVersion", "2024-11-05")
                putJsonObject("capabilities") {
                    putJsonObject("tools") { put("listChanged", false) }
                    putJsonObject("resources") { put("listChanged", false) }
                }
                putJsonObject("serverInfo") {
                    put("name", "taskforge-obsidian")
                    put("version", "3.1.2")
                }
            }

            "ping" -> buildJsonObject {}

            "tools/list" -> buildJsonObject {
                put("tools", McpToolCatalog.toolDefinitions())
            }

            "tools/call" -> {
                val toolName = params.str("name")
                    ?: throw IllegalArgumentException("Missing tool name")
                val args = params["arguments"] as? JsonObject ?: buildJsonObject {}
                try {
                    val textPayload = callTool(toolName, args)
                    buildJsonObject {
                        putJsonArray("content") {
                            add(buildJsonObject {
                                put("type", "text")
                                put("text", textPayload)
                            })
                        }
                        put("isError", false)
                    }
                } catch (e: TaskForgeException) {
                    val errBody = buildJsonObject {
                        put("code", e.code.wireCode)
                        put("message", e.message)
                        e.hint?.let { put("hint", it) }
                    }
                    buildJsonObject {
                        putJsonArray("content") {
                            add(buildJsonObject {
                                put("type", "text")
                                put("text", json.encodeToString(errBody))
                            })
                        }
                        put("isError", true)
                    }
                }
            }

            "resources/list" -> buildJsonObject {
                putJsonArray("resources") {
                    add(res("taskforge://dialect", "Vault Dialect Contract"))
                    add(res("taskforge://spaces", "Saved Spaces"))
                    add(res("taskforge://summary/today", "Today's Tasks Summary"))
                    add(res("taskforge://projects", "Obsidian Vault Projects"))
                }
            }

            "resources/read" -> {
                val uri = params.str("uri") ?: throw IllegalArgumentException("Missing resource uri")
                val snap = service.getSnapshot(forceRefresh = true)
                val content = when (uri) {
                    "taskforge://dialect" -> json.encodeToString(snap.dialect.toDialectJsonObject())
                    "taskforge://spaces" -> json.encodeToString(snap.spaces)
                    "taskforge://summary/today" -> {
                        val tasks = service.listTasks(TaskFilter(smartView = SmartView.TODAY), forceRefresh = false)
                        json.encodeToString(tasks)
                    }
                    "taskforge://projects" -> json.encodeToString(snap.projects)
                    else -> throw IllegalArgumentException("Unknown resource URI: $uri")
                }
                buildJsonObject {
                    putJsonArray("contents") {
                        add(buildJsonObject {
                            put("uri", uri)
                            put("mimeType", "application/json")
                            put("text", content)
                        })
                    }
                }
            }

            else -> throw IllegalArgumentException("Unsupported method: $method")
        }
    }

    private fun res(uri: String, name: String) = buildJsonObject {
        put("uri", uri)
        put("name", name)
        put("mimeType", "application/json")
    }

    private suspend fun callTool(name: String, args: JsonObject): String {
        return when (name) {
            "add_task", "create_task" -> {
                val req = parseNewTaskRequest(args)
                val upsert = args.bool("upsert") == true
                val task = if (upsert) {
                    val explicit = req.explicitId ?: throw TaskForgeException(ErrorCode.USAGE_ERROR, "--upsert requires 'id'")
                    service.upsertTask(explicit, req)
                } else {
                    service.createTask(req)
                }
                json.encodeToString(buildJsonObject { put("task", taskJson(task)) })
            }

            "bulk_add_tasks" -> {
                val items = args.objArray("items")
                val outcomes = items.map { item ->
                    runCatching {
                        val t = service.createTask(parseNewTaskRequest(item))
                        BulkOutcomeItem(id = t.stableId ?: t.id, ok = true, task = t)
                    }.getOrElse { e ->
                        BulkOutcomeItem(id = item.str("title") ?: "item", ok = false, error = e.message)
                    }
                }
                json.encodeToString(buildJsonObject {
                    put("created_count", outcomes.count { it.ok })
                    put("outcomes", json.encodeToJsonElement(outcomes))
                })
            }

            "query_tasks" -> {
                val res = service.queryTasks(
                    query = args.str("query"),
                    spaceId = args.str("space"),
                    quickFilterIds = args.strList("quick_filters") ?: emptyList(),
                    sortBy = args.str("sort") ?: "due",
                    limit = args.int("limit"),
                    offset = args.int("offset") ?: 0,
                    includeBody = args.bool("include_body") == true,
                    forceRefresh = true
                )
                json.encodeToString(res)
            }

            "list_tasks" -> {
                val view = args.str("view")?.let { v ->
                    SmartView.entries.firstOrNull { it.name.equals(v, ignoreCase = true) }
                } ?: SmartView.ALL
                val tasks = service.listTasks(
                    TaskFilter(
                        smartView = view,
                        status = args.str("status")?.let { TaskStatus.fromYaml(it) },
                        project = args.str("project"),
                        tag = args.str("tag"),
                        searchQuery = args.str("search"),
                        includeCompleted = args.bool("includeCompleted") ?: true
                    ),
                    forceRefresh = true
                )
                json.encodeToString(tasks)
            }

            "get_task" -> {
                val id = args.requireStr("id")
                val task = service.resolveTask(id, forceRefresh = true)
                json.encodeToString(buildJsonObject { put("task", taskJson(task)) })
            }

            "get_tasks" -> {
                val ids = args.strList("ids") ?: throw TaskForgeException(ErrorCode.USAGE_ERROR, "Missing 'ids'")
                val snap = service.getSnapshot(forceRefresh = true)
                val outcomes = ids.map { ref ->
                    val found = snap.tasks.firstOrNull { it.stableId == ref || it.id == ref }
                    if (found != null) BulkOutcomeItem(id = ref, ok = true, task = found)
                    else BulkOutcomeItem(id = ref, ok = false, error = "Task not found: $ref")
                }
                json.encodeToString(outcomes)
            }

            "update_task" -> {
                val id = args.requireStr("id")
                val updated = service.updateTask(id, parseMutation(args))
                json.encodeToString(buildJsonObject { put("task", taskJson(updated)) })
            }

            "bulk_update_tasks" -> {
                val patch = args["patch"] as? JsonObject ?: throw TaskForgeException(ErrorCode.USAGE_ERROR, "Missing 'patch'")
                val mutation = parseMutation(patch)
                val res = service.bulkExecute(
                    ids = args.strList("ids"),
                    query = args.str("query"),
                    acknowledgeCount = args.int("acknowledge_count"),
                    acknowledgeIds = args.strList("acknowledge_ids"),
                    dryRun = args.bool("dry_run") == true
                ) { t ->
                    val updated = service.updateTask(t.id, mutation)
                    BulkOutcomeItem(id = updated.stableId ?: updated.id, ok = true, task = updated)
                }
                json.encodeToString(res)
            }

            "complete_task" -> {
                val id = args.requireStr("id")
                val res = service.completeTaskDetailed(id)
                json.encodeToString(res)
            }

            "bulk_complete_tasks" -> {
                val res = service.bulkExecute(
                    ids = args.strList("ids"),
                    query = args.str("query"),
                    acknowledgeCount = args.int("acknowledge_count"),
                    acknowledgeIds = args.strList("acknowledge_ids"),
                    dryRun = args.bool("dry_run") == true
                ) { t ->
                    val c = service.completeTaskDetailed(t.id)
                    BulkOutcomeItem(id = c.task.stableId ?: c.task.id, ok = true, task = c.task, was_dependency_blocked = c.was_dependency_blocked)
                }
                json.encodeToString(res)
            }

            "archive_task" -> {
                val id = args.requireStr("id")
                val archived = service.archiveTask(id)
                json.encodeToString(buildJsonObject { put("task", taskJson(archived)) })
            }

            "delete_task" -> {
                val id = args.requireStr("id")
                val confirm = args.requireStr("confirm_title")
                val ok = service.deleteTask(id, confirmTitle = confirm, requireConfirm = true)
                json.encodeToString(buildJsonObject { put("deleted", ok); put("id", id) })
            }

            "bulk_delete_tasks" -> {
                val res = service.bulkExecute(
                    ids = args.strList("ids"),
                    query = args.str("query"),
                    acknowledgeCount = args.int("acknowledge_count"),
                    acknowledgeIds = args.strList("acknowledge_ids"),
                    dryRun = args.bool("dry_run") == true,
                    requireAcknowledgeTrue = true,
                    acknowledgeFlag = args.bool("acknowledge") == true
                ) { t ->
                    val ok = service.deleteTask(t.id)
                    BulkOutcomeItem(id = t.stableId ?: t.id, ok = ok)
                }
                json.encodeToString(res)
            }

            "move_task" -> {
                val id = args.requireStr("id")
                val dest = args.requireStr("target_path")
                val moved = service.moveTask(id, dest, args.str("section"))
                json.encodeToString(buildJsonObject { put("task", taskJson(moved)) })
            }

            "bulk_move_tasks" -> {
                val dest = args.requireStr("target_path")
                val sec = args.str("section")
                val res = service.bulkExecute(
                    ids = args.strList("ids"),
                    query = args.str("query"),
                    acknowledgeCount = args.int("acknowledge_count"),
                    acknowledgeIds = args.strList("acknowledge_ids"),
                    dryRun = args.bool("dry_run") == true
                ) { t ->
                    val moved = service.moveTask(t.id, dest, sec)
                    BulkOutcomeItem(id = moved.stableId ?: moved.id, ok = true, task = moved)
                }
                json.encodeToString(res)
            }

            "move_note" -> {
                val ok = service.noteService.moveNote(args.requireStr("path"), args.requireStr("dest"))
                service.refresh()
                json.encodeToString(buildJsonObject { put("moved", ok) })
            }

            "delete_note" -> {
                val trashPath = service.noteService.deleteNote(args.requireStr("path"), args.requireStr("confirm_title"))
                service.refresh()
                json.encodeToString(buildJsonObject { put("deleted", true); put("trash_path", trashPath) })
            }

            "create_note" -> {
                val snap = service.ensureNotQuarantined()
                val createdPath = service.noteService.createNote(
                    title = args.str("title") ?: "Untitled",
                    content = args.str("content") ?: "",
                    folder = args.str("folder"),
                    daily = args.bool("daily") == true,
                    dialect = snap.dialect
                )
                service.refresh()
                json.encodeToString(buildJsonObject { put("path", createdPath) })
            }

            "read_note" -> {
                val res = service.noteService.readNote(args.requireStr("path"))
                json.encodeToString(res)
            }

            "list_meeting_notes" -> {
                val snap = service.getSnapshot(forceRefresh = true)
                val list = service.noteService.listMeetingNotes(
                    allTasks = snap.tasks,
                    series = args.str("series"),
                    fromDate = args.str("from"),
                    toDate = args.str("to"),
                    includeOpenItems = args.bool("open_items") == true,
                    includeClosed = args.bool("include_closed") == true
                )
                json.encodeToString(list)
            }

            "patch_note_block" -> {
                service.ensureNotQuarantined()
                val res = service.noteService.patchNoteBlock(
                    relativePath = args.requireStr("path"),
                    blockId = args.requireStr("block_id"),
                    op = args.requireStr("op"),
                    newRaw = args.str("new_raw"),
                    position = args.str("position"),
                    offset = args.int("offset"),
                    secondId = args.str("second_id"),
                    expectedDigest = args.requireStr("expected_digest"),
                    onConflict = args.str("on_conflict") ?: "reject",
                    dryRun = args.bool("dry_run") == true
                )
                service.refresh()
                json.encodeToString(res)
            }

            "update_note" -> {
                val snap = service.ensureNotQuarantined()
                val res = service.noteService.updateNote(
                    relativePath = args.requireStr("path"),
                    content = args["content"]?.jsonPrimitive?.content ?: "",
                    expectedDigest = args.requireStr("expected_digest"),
                    dialect = snap.dialect,
                    dryRun = args.bool("dry_run") == true
                )
                service.refresh()
                json.encodeToString(res)
            }

            "patch_note_frontmatter" -> {
                service.ensureNotQuarantined()
                val res = service.noteService.patchNoteFrontmatter(
                    relativePath = args.requireStr("path"),
                    key = args.requireStr("key"),
                    value = args["value"],
                    remove = args.bool("remove") == true,
                    expectedDigest = args.requireStr("expected_digest"),
                    dryRun = args.bool("dry_run") == true
                )
                service.refresh()
                json.encodeToString(res)
            }

            "convert_task" -> {
                val converted = service.convertTask(args.requireStr("id"), args.bool("dry_run") == true)
                json.encodeToString(buildJsonObject { put("task", taskJson(converted)) })
            }

            "bulk_convert_tasks" -> {
                val dry = args.bool("dry_run") == true
                val res = service.bulkExecute(
                    ids = args.strList("ids"),
                    query = args.str("query"),
                    acknowledgeCount = args.int("acknowledge_count"),
                    acknowledgeIds = args.strList("acknowledge_ids"),
                    dryRun = dry
                ) { t ->
                    val converted = service.convertTask(t.id, dry)
                    BulkOutcomeItem(id = converted.stableId ?: converted.id, ok = true, task = converted)
                }
                json.encodeToString(res)
            }

            "outdent_task" -> {
                val updated = service.outdentTask(args.requireStr("id"))
                json.encodeToString(buildJsonObject { put("task", taskJson(updated)) })
            }

            "bulk_reparent_tasks" -> {
                val parentArg = args.str("parent")
                val mutation = if (parentArg == "clear" || parentArg == null) {
                    TaskMutation(clearParent = true)
                } else {
                    TaskMutation(parent = parentArg)
                }
                val res = service.bulkExecute(
                    ids = args.strList("ids"),
                    query = args.str("query"),
                    acknowledgeCount = args.int("acknowledge_count"),
                    acknowledgeIds = args.strList("acknowledge_ids"),
                    dryRun = args.bool("dry_run") == true
                ) { t ->
                    val updated = service.updateTask(t.id, mutation)
                    BulkOutcomeItem(id = updated.stableId ?: updated.id, ok = true, task = updated)
                }
                json.encodeToString(res)
            }

            "lint_task" -> {
                val lines = args.strList("lines") ?: throw TaskForgeException(ErrorCode.USAGE_ERROR, "Missing 'lines'")
                json.encodeToString(service.lintTask(lines))
            }

            "normalize_references" -> {
                json.encodeToString(service.normalizeReferences(args.bool("dry_run") == true))
            }

            "doctor" -> {
                json.encodeToString(service.doctor())
            }

            "list_spaces" -> {
                val includeCounts = args.bool("include_counts") == true
                val spaces = service.listSpaces(includeCounts).map { (sp, cnt) ->
                    buildJsonObject {
                        put("id", sp.id)
                        put("slug", sp.slug)
                        put("name", sp.name)
                        put("icon", sp.icon)
                        sp.color?.let { put("color", it) }
                        if (cnt != null) put("count", cnt)
                    }
                }
                json.encodeToString(spaces)
            }

            "get_dialect" -> {
                val snap = service.getSnapshot(forceRefresh = true)
                json.encodeToString(snap.dialect.toDialectJsonObject())
            }

            "list_properties" -> json.encodeToString(service.listProperties())

            "set_property" -> {
                val prop = CustomPropertyDef(
                    key = args.requireStr("key"),
                    type = args.str("type") ?: "text",
                    options = args.strList("options") ?: emptyList(),
                    scope = args.str("scope") ?: "all"
                )
                json.encodeToString(service.setProperty(prop))
            }

            "move_property" -> {
                json.encodeToString(service.moveProperty(args.requireStr("key"), args.str("before"), args.str("after")))
            }

            "delete_property" -> {
                json.encodeToString(service.deleteProperty(args.requireStr("key")))
            }

            "get_space" -> json.encodeToString(service.getSpace(args.str("id")))

            "set_space" -> {
                val spName = args.requireStr("name")
                val slug = args.str("slug") ?: spName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
                val id = args.str("id") ?: "space-$slug"
                val existing = runCatching { service.getSpace(id).firstOrNull() }.getOrNull()
                val updated = (existing ?: SpaceDefinition(id = id, slug = slug, name = spName, sections = listOf(SpaceSection()))).copy(
                    name = spName,
                    slug = slug,
                    icon = args.str("icon") ?: existing?.icon ?: "list",
                    color = args.long("color") ?: existing?.color,
                    hidden = args.bool("hidden") ?: existing?.hidden ?: false
                )
                json.encodeToString(service.setSpace(updated))
            }

            "move_space" -> {
                val id = args.requireStr("id")
                val before = args.str("before")
                val after = args.str("after")
                val spaces = service.getSpace(null).toMutableList()
                val idx = spaces.indexOfFirst { it.id == id || it.slug == id }
                if (idx < 0) throw TaskForgeException(ErrorCode.NOT_FOUND, "Space not found: $id")
                val item = spaces.removeAt(idx)
                val targetIdx = when {
                    before != null -> spaces.indexOfFirst { it.id == before || it.slug == before }.takeIf { it >= 0 } ?: spaces.size
                    after != null -> spaces.indexOfFirst { it.id == after || it.slug == after }.takeIf { it >= 0 }?.plus(1) ?: spaces.size
                    else -> spaces.size
                }
                spaces.add(targetIdx.coerceIn(0, spaces.size), item)
                spaces.forEachIndexed { i, sp -> service.setSpace(sp.copy(displayOrder = i)) }
                json.encodeToString(spaces.mapIndexed { i, sp -> sp.copy(displayOrder = i) })
            }

            "delete_space" -> {
                val ok = service.deleteSpace(args.requireStr("id"))
                json.encodeToString(buildJsonObject { put("deleted", ok) })
            }

            "validate_space" -> {
                val spObj = args["space"] as? JsonObject ?: throw TaskForgeException(ErrorCode.USAGE_ERROR, "Missing 'space'")
                val sp = VaultSettingsCodec.json.decodeFromJsonElement<SpaceDefinition>(spObj)
                json.encodeToString(service.validateSpace(sp))
            }

            "set_section" -> {
                val sp = service.getSpace(args.requireStr("space_id")).first()
                val secId = args.requireStr("section_id")
                val secs = sp.sections.toMutableList()
                val idx = secs.indexOfFirst { it.id == secId }
                val existing = if (idx >= 0) secs[idx] else SpaceSection(id = secId)
                val updatedSec = existing.copy(
                    kind = args.str("kind") ?: existing.kind,
                    groupBy = args.str("group_by") ?: existing.groupBy,
                    kanbanMode = args.bool("kanban_mode") ?: existing.kanbanMode
                )
                if (idx >= 0) secs[idx] = updatedSec else secs.add(updatedSec)
                json.encodeToString(service.setSpace(sp.copy(sections = secs)))
            }

            "move_section" -> {
                val sp = service.getSpace(args.requireStr("space_id")).first()
                val secId = args.requireStr("section_id")
                val secs = sp.sections.toMutableList()
                val idx = secs.indexOfFirst { it.id == secId }
                if (idx < 0) throw TaskForgeException(ErrorCode.NOT_FOUND, "Section not found: $secId")
                val item = secs.removeAt(idx)
                val before = args.str("before")
                val after = args.str("after")
                val targetIdx = when {
                    before != null -> secs.indexOfFirst { it.id == before }.takeIf { it >= 0 } ?: secs.size
                    after != null -> secs.indexOfFirst { it.id == after }.takeIf { it >= 0 }?.plus(1) ?: secs.size
                    else -> secs.size
                }
                secs.add(targetIdx.coerceIn(0, secs.size), item)
                json.encodeToString(service.setSpace(sp.copy(sections = secs)))
            }

            "delete_section" -> {
                val sp = service.getSpace(args.requireStr("space_id")).first()
                val secId = args.requireStr("section_id")
                json.encodeToString(service.setSpace(sp.copy(sections = sp.sections.filterNot { it.id == secId })))
            }

            "set_space_defaults" -> {
                val sp = service.getSpace(args.requireStr("space_id")).first()
                val updated = sp.copy(
                    defaultTags = args.strList("default_tags") ?: sp.defaultTags,
                    defaultProjects = args.strList("default_projects") ?: sp.defaultProjects,
                    defaultContexts = args.strList("default_contexts") ?: sp.defaultContexts
                )
                json.encodeToString(service.setSpace(updated))
            }

            "set_quick_filter" -> {
                val sp = service.getSpace(args.requireStr("space_id")).first()
                val qfId = args.requireStr("filter_id")
                val qfName = args.requireStr("name")
                val conds = (args["conditions"] as? JsonArray)?.mapNotNull {
                    runCatching { VaultSettingsCodec.json.decodeFromJsonElement<FilterCondition>(it) }.getOrNull()
                } ?: emptyList()
                val list = sp.quickFilterGroups.toMutableList()
                val idx = list.indexOfFirst { it.id == qfId }
                val item = QuickFilterGroup(id = qfId, name = qfName, filterGroup = FilterGroup(id = "$qfId-g", conditions = conds))
                if (idx >= 0) list[idx] = item else list.add(item)
                json.encodeToString(service.setSpace(sp.copy(quickFilterGroups = list)))
            }

            "move_quick_filter" -> {
                val sp = service.getSpace(args.requireStr("space_id")).first()
                val qfId = args.requireStr("filter_id")
                val list = sp.quickFilterGroups.toMutableList()
                val idx = list.indexOfFirst { it.id == qfId }
                if (idx < 0) throw TaskForgeException(ErrorCode.NOT_FOUND, "Quick filter not found: $qfId")
                val item = list.removeAt(idx)
                val before = args.str("before")
                val after = args.str("after")
                val targetIdx = when {
                    before != null -> list.indexOfFirst { it.id == before }.takeIf { it >= 0 } ?: list.size
                    after != null -> list.indexOfFirst { it.id == after }.takeIf { it >= 0 }?.plus(1) ?: list.size
                    else -> list.size
                }
                list.add(targetIdx.coerceIn(0, list.size), item)
                json.encodeToString(service.setSpace(sp.copy(quickFilterGroups = list)))
            }

            "delete_quick_filter" -> {
                val sp = service.getSpace(args.requireStr("space_id")).first()
                val qfId = args.requireStr("filter_id")
                json.encodeToString(service.setSpace(sp.copy(quickFilterGroups = sp.quickFilterGroups.filterNot { it.id == qfId })))
            }

            "init_vault_settings" -> {
                val snap = service.initializeVaultSettings(args.str("preset"))
                json.encodeToString(buildJsonObject {
                    put("initialized", true)
                    put("preset", snap.dialect.presetName)
                    put("spaces_count", snap.spaces.size)
                })
            }

            "list_projects" -> json.encodeToString(service.listProjects(forceRefresh = true))

            "get_calendar_agenda" -> {
                val start = args.str("startDate")?.let { LocalDate.parse(it) } ?: LocalDate.now()
                val end = args.str("endDate")?.let { LocalDate.parse(it) } ?: start.plusDays(6)
                json.encodeToString(service.getCalendarAgenda(start, end, forceRefresh = true))
            }

            "get_kanban" -> {
                val by = KanbanGroupBy.fromString(args.str("groupBy"))
                json.encodeToString(service.buildKanban(groupBy = by, projectFilter = args.str("project"), forceRefresh = true))
            }

            else -> throw TaskForgeException(ErrorCode.USAGE_ERROR, "Unknown tool: $name")
        }
    }

    private fun parseNewTaskRequest(args: JsonObject): NewTaskRequest {
        val quickExpr = args.str("quickExpression")
        val base = if (!quickExpr.isNullOrBlank()) {
            QuickCaptureParser.parse(quickExpr)
        } else {
            NewTaskRequest(title = args.str("title") ?: throw TaskForgeException(ErrorCode.USAGE_ERROR, "Missing 'title' or 'quickExpression'"))
        }
        val explicitProjects = args.strList("projects")
        val singleProj = args.str("project")
        val mergedProjects = when {
            explicitProjects != null -> explicitProjects
            singleProj != null -> listOf(singleProj)
            else -> base.effectiveProjects
        }
        return base.copy(
            title = args.str("title") ?: base.title,
            status = args.str("status")?.let { TaskStatus.fromYaml(it) } ?: base.status,
            dueDate = args.str("due") ?: base.dueDate,
            scheduledDate = args.str("scheduled") ?: base.scheduledDate,
            startDate = args.str("start") ?: base.startDate,
            priority = args.str("priority")?.let { TaskPriority.fromString(it) } ?: base.priority,
            project = mergedProjects.firstOrNull(),
            projects = mergedProjects,
            contexts = args.strList("contexts") ?: base.contexts,
            tags = args.strList("tags") ?: base.tags,
            parent = args.str("parent") ?: base.parent,
            dependsOn = args.strList("depends_on") ?: base.dependsOn,
            onCompletion = args.str("on_completion")?.let { OnCompletionAction.fromString(it) } ?: base.onCompletion,
            durationMinutes = args.int("duration") ?: base.durationMinutes,
            description = args.str("description") ?: base.description,
            recurrence = args.str("recurrence")?.let { RecurrenceRule.parse(it) } ?: base.recurrence,
            reminderAt = args.str("reminder") ?: base.reminderAt,
            props = (args["props"] as? JsonObject)?.toMap() ?: base.props,
            assignId = args.bool("assign_id") ?: base.assignId,
            explicitId = args.str("id") ?: base.explicitId,
            spaceId = args.str("space") ?: base.spaceId,
            inlineFileRelativePath = args.str("inlineFile") ?: args.str("file") ?: base.inlineFileRelativePath
        )
    }

    private fun parseMutation(args: JsonObject): TaskMutation {
        val dueArg = args.str("due")
        val schedArg = args.str("scheduled")
        val startArg = args.str("start")
        val projArg = args.str("project")
        val parentArg = args.str("set_parent") ?: args.str("parent")
        val remArg = args.str("reminder")
        val recArg = args.str("recurrence")

        return TaskMutation(
            title = args.str("title"),
            status = args.str("status")?.let { TaskStatus.fromYaml(it) },
            priority = args.str("priority")?.let { TaskPriority.fromString(it) },
            dueDate = dueArg?.takeIf { it != "clear" },
            clearDueDate = dueArg == "clear",
            scheduledDate = schedArg?.takeIf { it != "clear" },
            clearScheduledDate = schedArg == "clear",
            startDate = startArg?.takeIf { it != "clear" },
            clearStartDate = startArg == "clear",
            project = projArg?.takeIf { it != "clear" },
            projects = args.strList("projects"),
            clearProject = projArg == "clear",
            contexts = args.strList("contexts"),
            parent = parentArg?.takeIf { it != "clear" },
            clearParent = args.bool("clear_parent") == true || parentArg == "clear",
            dependsOn = args.strList("depends_on"),
            onCompletion = args.str("on_completion")?.let { OnCompletionAction.fromString(it) },
            durationMinutes = args.int("duration"),
            tags = args.strList("tags"),
            addTags = args.strList("add_tags") ?: emptyList(),
            removeTags = args.strList("remove_tags") ?: emptyList(),
            description = args.str("description"),
            recurrence = recArg?.takeIf { it != "clear" }?.let { RecurrenceRule.parse(it) },
            clearRecurrence = recArg == "clear",
            reminderAt = remArg?.takeIf { it != "clear" },
            clearReminderAt = remArg == "clear",
            appendNote = args.str("append_note"),
            appendLogEntry = args.str("logEntry"),
            setProps = (args["set_props"] as? JsonObject)?.toMap() ?: emptyMap(),
            clearProps = args.strList("clear_props") ?: emptyList(),
            skipOccurrenceDate = args.str("skip_occurrence"),
            assignId = args.bool("assign_id") == true,
            setId = args.str("set_id"),
            ifHash = args.str("if_hash")
        )
    }

    private fun taskJson(task: TaskItem): JsonObject {
        val base = json.encodeToJsonElement(task).jsonObject.toMutableMap()
        base["deeplink"] = JsonPrimitive(task.deeplink)
        return JsonObject(base)
    }

    private fun encodeError(id: JsonElement, code: Int, message: String): String {
        val obj = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            putJsonObject("error") {
                put("code", code)
                put("message", message)
            }
        }
        return json.encodeToString(obj)
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.requireStr(key: String): String =
        str(key) ?: throw TaskForgeException(ErrorCode.USAGE_ERROR, "Missing required argument '$key'")

    private fun JsonObject.bool(key: String): Boolean? =
        this[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.booleanOrNull

    private fun JsonObject.int(key: String): Int? =
        this[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.intOrNull

    private fun JsonObject.long(key: String): Long? =
        this[key]?.takeUnless { it is JsonNull }?.jsonPrimitive?.longOrNull

    private fun JsonObject.strList(key: String): List<String>? =
        (this[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }

    private fun JsonObject.objArray(key: String): List<JsonObject> =
        (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?: throw TaskForgeException(ErrorCode.USAGE_ERROR, "Missing array '$key'")
}
