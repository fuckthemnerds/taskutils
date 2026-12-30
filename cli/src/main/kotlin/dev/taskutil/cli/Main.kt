package dev.taskutil.cli

import dev.taskutil.cli.mcp.McpServer
import dev.taskutil.core.config.SpaceDefinition
import dev.taskutil.core.config.VaultSettingsCodec
import dev.taskutil.core.model.ErrorCode
import dev.taskutil.core.model.KanbanGroupBy
import dev.taskutil.core.model.NewTaskRequest
import dev.taskutil.core.model.RecurrenceRule
import dev.taskutil.core.model.SmartView
import dev.taskutil.core.model.TaskFilter
import dev.taskutil.core.model.TaskUtilException
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskMutation
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskStatus
import dev.taskutil.core.parser.QuickCaptureParser
import dev.taskutil.core.service.BulkOutcomeItem
import dev.taskutil.core.service.VaultTaskService
import dev.taskutil.core.storage.NioVaultStorageAdapter
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.LocalDate
import java.time.YearMonth
import kotlin.system.exitProcess

private val prettyJson = Json {
    prettyPrint = true
    encodeDefaults = true
}

fun main(args: Array<String>) {
    val parsed = parseGlobalOptions(args)
    val vaultPath = resolveVaultPath(parsed.vaultPath)
    val service = VaultTaskService(NioVaultStorageAdapter(vaultPath))

    val cmd = parsed.remainingArgs.firstOrNull() ?: "help"
    val cmdArgs = if (parsed.remainingArgs.size > 1) parsed.remainingArgs.drop(1) else emptyList()

    try {
        runCommand(cmd, cmdArgs, parsed.jsonOutput, vaultPath, service)
    } catch (e: TaskUtilException) {
        if (parsed.jsonOutput) {
            val err = buildJsonObject {
                put("ok", false)
                put("code", e.code.wireCode)
                put("message", e.message)
                e.hint?.let { put("hint", it) }
            }
            println(prettyJson.encodeToString(err))
        } else {
            System.err.println("Error [${e.code.wireCode}]: ${e.message}")
            e.hint?.let { System.err.println("Hint: $it") }
        }
        exitProcess(e.code.cliExitCode)
    } catch (e: Exception) {
        if (parsed.jsonOutput) {
            val err = buildJsonObject {
                put("ok", false)
                put("code", ErrorCode.IO_ERROR.wireCode)
                put("message", e.message ?: "Unexpected error")
            }
            println(prettyJson.encodeToString(err))
        } else {
            System.err.println("Error: ${e.message}")
        }
        exitProcess(ErrorCode.IO_ERROR.cliExitCode)
    }
}

private fun runCommand(
    cmd: String,
    cmdArgs: List<String>,
    jsonOutput: Boolean,
    vaultPath: Path,
    service: VaultTaskService
) {
    when (cmd) {
        "mcp" -> McpServer(service).runStdio()
        "help", "--help", "-h" -> printHelp()

        "doctor" -> runBlocking {
            val report = service.doctor()
            if (jsonOutput) {
                emitOk(buildJsonObject { put("doctor", prettyJson.encodeToJsonElement(report)) })
            } else {
                println("TaskUtil Doctor ($vaultPath):")
                println("  Healthy:      ${report.healthy}")
                println("  Quarantined:  ${report.quarantined}")
                println("  Preset:       ${report.dialect_preset} (settings.json present=${report.settings_present})")
                println("  Counts:       ${report.tasks_count} tasks, ${report.projects_count} projects, ${report.spaces_count} spaces")
                report.warnings.forEach { println("  Warning:      $it") }
            }
            if (report.quarantined) exitProcess(ErrorCode.SETTINGS_QUARANTINED.cliExitCode)
        }

        "dialect" -> runBlocking {
            val snap = service.getSnapshot(forceRefresh = true)
            if (jsonOutput) {
                emitOk(buildJsonObject { put("dialect", snap.dialect.toDialectJsonObject()) })
            } else {
                println("Dialect preset: ${snap.dialect.presetName}")
                println("YamlNotes folder: ${snap.dialect.yamlNotes.folder} (status key=${snap.dialect.yamlNotes.fieldNames.status})")
                println("Inline file: ${snap.dialect.newTaskDefaults.inlineFile} (format=${snap.dialect.inline.writeFormat.name.lowercase()})")
            }
        }

        "spaces" -> runBlocking {
            val flags = parseFlags(cmdArgs)
            val counts = flags["counts"] == "true"
            val list = service.listSpaces(includeCounts = counts)
            if (jsonOutput) {
                val arr = list.map { (sp, cnt) ->
                    buildJsonObject {
                        put("id", sp.id)
                        put("slug", sp.slug)
                        put("name", sp.name)
                        put("icon", sp.icon)
                        if (cnt != null) put("count", cnt)
                    }
                }
                emitOk(buildJsonObject { put("spaces", prettyJson.encodeToJsonElement(arr)) })
            } else {
                list.forEach { (sp, cnt) ->
                    val cStr = cnt?.let { " ($it tasks)" } ?: ""
                    println("  • ${sp.name} [${sp.slug}]$cStr")
                }
            }
        }

        "settings" -> runBlocking {
            val sub = cmdArgs.firstOrNull() ?: "doctor"
            val rest = cmdArgs.drop(1)
            val flags = parseFlags(rest)
            when (sub) {
                "init" -> {
                    val snap = service.initializeVaultSettings(flags["preset"])
                    if (jsonOutput) {
                        emitOk(buildJsonObject {
                            put("initialized", true)
                            put("preset", snap.dialect.presetName)
                            put("spaces_count", snap.spaces.size)
                        })
                    } else {
                        println("Initialized taskutil/Settings/ (preset=${snap.dialect.presetName}, ${snap.spaces.size} spaces)")
                    }
                }
                else -> runCommand("doctor", rest, jsonOutput, vaultPath, service)
            }
        }

        "query" -> runBlocking {
            val (flags, positionals) = parseFlagsAndPositionals(cmdArgs)
            val expr = positionals.joinToString(" ").trim()
            val res = service.queryTasks(
                query = expr.ifBlank { null },
                spaceId = flags["space"],
                quickFilterIds = flags["quick-filter"]?.split(',') ?: emptyList(),
                sortBy = flags["sort"] ?: "due",
                limit = flags["limit"]?.toIntOrNull(),
                offset = flags["offset"]?.toIntOrNull() ?: 0,
                includeBody = flags["include-body"] == "true",
                forceRefresh = true
            )
            if (jsonOutput) {
                emitOk(prettyJson.encodeToJsonElement(res).jsonObject)
            } else {
                printTaskList(res.tasks)
                if (res.truncated) println("... truncated (next_offset=${res.next_offset}, total=${res.count})")
            }
        }

        "projects" -> runBlocking {
            val projects = service.listProjects(forceRefresh = true)
            if (jsonOutput) {
                emitOk(buildJsonObject { put("projects", prettyJson.encodeToJsonElement(projects)) })
            } else {
                if (projects.isEmpty()) println("No projects found in $vaultPath")
                else projects.forEach { p ->
                    println("  [${p.type.yamlValue}] ${p.name} (id=${p.id}, color=${p.colorHex ?: "-"})")
                }
            }
        }

        "list", "ls" -> runBlocking {
            val opts = parseFlags(cmdArgs)
            val spaceId = opts["space"]
            if (!spaceId.isNullOrBlank()) {
                val res = service.queryTasks(
                    spaceId = spaceId,
                    limit = opts["limit"]?.toIntOrNull(),
                    offset = opts["offset"]?.toIntOrNull() ?: 0,
                    includeBody = opts["include-body"] == "true",
                    forceRefresh = true
                )
                if (jsonOutput) emitOk(prettyJson.encodeToJsonElement(res).jsonObject)
                else printTaskList(res.tasks)
            } else {
                val view = opts["view"]?.let { v ->
                    SmartView.entries.firstOrNull { it.name.equals(v, ignoreCase = true) }
                } ?: SmartView.ALL
                val tasks = service.listTasks(
                    TaskFilter(
                        smartView = view,
                        status = opts["status"]?.let { TaskStatus.fromYaml(it) },
                        project = opts["project"],
                        tag = opts["tag"],
                        searchQuery = opts["search"],
                        includeCompleted = opts["open-only"] != "true"
                    ),
                    forceRefresh = true
                )
                if (jsonOutput) emitOk(buildJsonObject {
                    put("count", tasks.size)
                    put("tasks", prettyJson.encodeToJsonElement(tasks))
                }) else printTaskList(tasks)
            }
        }

        "get" -> runBlocking {
            val id = cmdArgs.firstOrNull() ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "Usage: tasks get <id>")
            val task = service.resolveTask(id, forceRefresh = true)
            if (jsonOutput) {
                emitOk(buildJsonObject { put("task", prettyJson.encodeToJsonElement(task)) })
            } else {
                println("ID:          ${task.id}")
                println("Stable ID:   ${task.stableId ?: "-"}")
                println("Hash:        ${task.contentHash}")
                println("Deeplink:    ${task.deeplink}")
                println("Title:       ${task.title}")
                println("Status:      ${task.status.displayName}")
                println("Priority:    ${task.priority.displayName}")
                println("Projects:    ${task.effectiveProjects.joinToString(", ").ifEmpty { "-" }}")
                println("Contexts:    ${task.contexts.joinToString(", ").ifEmpty { "-" }}")
                println("Due:         ${task.dueDate ?: "-"}")
                println("Scheduled:   ${task.scheduledDate ?: "-"}")
                println("Start:       ${task.startDate ?: "-"}")
                println("Recurrence:  ${task.recurrence?.toRRule() ?: "-"}")
                println("Source:      ${task.source.relativePath}")
                if (task.props.isNotEmpty()) println("Props:       ${task.props}")
            }
        }

        "add" -> runBlocking {
            val (flags, positionals, multiProps) = parseFlagsMultiAndPositionals(cmdArgs)
            val expr = positionals.joinToString(" ").trim()
            if (expr.isEmpty()) throw TaskUtilException(ErrorCode.USAGE_ERROR, "Usage: tasks add <title-or-quick-expr> [options]")
            val quick = QuickCaptureParser.parse(expr)
            val propsMap = parsePropAssignments(multiProps["prop"].orEmpty() + multiProps["set-prop"].orEmpty())
            val req = quick.copy(
                dueDate = flags["due"] ?: quick.dueDate,
                scheduledDate = flags["scheduled"] ?: quick.scheduledDate,
                startDate = flags["start"] ?: quick.startDate,
                project = flags["project"] ?: quick.project,
                projects = flags["project"]?.let { listOf(it) } ?: quick.projects,
                parent = flags["parent"] ?: quick.parent,
                priority = flags["priority"]?.let { TaskPriority.fromString(it) } ?: quick.priority,
                recurrence = flags["recurrence"]?.let { RecurrenceRule.parse(it) } ?: quick.recurrence,
                reminderAt = flags["reminder"] ?: quick.reminderAt,
                description = flags["description"] ?: quick.description,
                props = propsMap,
                assignId = flags["assign-id"] == "true",
                explicitId = flags["id"],
                spaceId = flags["space"],
                inlineFileRelativePath = flags["inline"] ?: flags["file"]
            )
            val created = if (flags["upsert"] == "true") {
                val id = req.explicitId ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "--upsert requires --id")
                service.upsertTask(id, req)
            } else {
                service.createTask(req)
            }
            if (jsonOutput) {
                emitOk(buildJsonObject { put("task", prettyJson.encodeToJsonElement(created)) })
            } else {
                println("Created [${created.stableId ?: created.id}] ${created.title} -> ${created.source.relativePath}")
            }
        }

        "complete", "done" -> runBlocking {
            val id = cmdArgs.firstOrNull() ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "Usage: tasks done <id>")
            val res = service.completeTaskDetailed(id)
            if (jsonOutput) {
                emitOk(prettyJson.encodeToJsonElement(res).jsonObject)
            } else {
                println("Completed [${res.task.stableId ?: res.task.id}] ${res.task.title} (status=${res.task.status.yamlValue}, due=${res.task.dueDate ?: "-"})")
            }
        }

        "update", "edit" -> runBlocking {
            val (flags, positionals, multiProps) = parseFlagsMultiAndPositionals(cmdArgs)
            val setProps = parsePropAssignments(multiProps["set-prop"].orEmpty())
            val clearProps = multiProps["clear-prop"].orEmpty()
            val addTags = multiProps["add-tag"].orEmpty()
            val removeTags = multiProps["remove-tag"].orEmpty()
            val mutation = TaskMutation(
                title = flags["title"],
                status = flags["status"]?.let { TaskStatus.fromYaml(it) },
                priority = flags["priority"]?.let { TaskPriority.fromString(it) },
                dueDate = flags["due"]?.takeIf { it != "clear" },
                clearDueDate = flags["due"] == "clear",
                scheduledDate = flags["scheduled"]?.takeIf { it != "clear" },
                clearScheduledDate = flags["scheduled"] == "clear",
                startDate = flags["start"]?.takeIf { it != "clear" },
                clearStartDate = flags["start"] == "clear",
                project = flags["project"]?.takeIf { it != "clear" },
                clearProject = flags["project"] == "clear",
                parent = flags["parent"]?.takeIf { it != "clear" },
                clearParent = flags["parent"] == "clear" || flags["clear-parent"] == "true",
                recurrence = flags["recurrence"]?.takeIf { it != "clear" }?.let { RecurrenceRule.parse(it) },
                clearRecurrence = flags["recurrence"] == "clear",
                reminderAt = flags["reminder"]?.takeIf { it != "clear" },
                clearReminderAt = flags["reminder"] == "clear",
                description = flags["description"],
                appendNote = flags["append-note"],
                appendLogEntry = flags["log"],
                addTags = addTags,
                removeTags = removeTags,
                setProps = setProps,
                clearProps = clearProps,
                skipOccurrenceDate = flags["skip-occurrence"],
                assignId = flags["assign-id"] == "true",
                setId = flags["set-id"],
                ifHash = flags["if-hash"]
            )

            val bulkQuery = flags["query"]
            if (!bulkQuery.isNullOrBlank()) {
                val ackIds = multiProps["acknowledge-id"]?.flatMap { it.split(',') }?.filter { it.isNotBlank() }
                val res = service.bulkExecute(
                    ids = null,
                    query = bulkQuery,
                    acknowledgeCount = flags["acknowledge-count"]?.toIntOrNull(),
                    acknowledgeIds = ackIds,
                    dryRun = flags["dry-run"] == "true"
                ) { t ->
                    val updated = service.updateTask(t.id, mutation)
                    BulkOutcomeItem(id = updated.stableId ?: updated.id, ok = true, task = updated)
                }
                if (jsonOutput) emitOk(prettyJson.encodeToJsonElement(res).jsonObject)
                else println("Bulk update: matched=${res.matched_count}, applied=${res.applied_count}, dry_run=${res.dry_run}")
            } else {
                val id = positionals.firstOrNull() ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "Usage: tasks edit <id> [options]")
                val updated = service.updateTask(id, mutation)
                if (jsonOutput) emitOk(buildJsonObject { put("task", prettyJson.encodeToJsonElement(updated)) })
                else println("Updated [${updated.stableId ?: updated.id}] ${updated.title} (status=${updated.status.yamlValue})")
            }
        }

        "archive" -> runBlocking {
            val id = cmdArgs.firstOrNull() ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "Usage: tasks archive <id>")
            val archived = service.archiveTask(id)
            if (jsonOutput) emitOk(buildJsonObject { put("task", prettyJson.encodeToJsonElement(archived)) })
            else println("Archived [${archived.stableId ?: archived.id}] -> ${archived.source.relativePath}")
        }

        "rm", "delete" -> runBlocking {
            val (flags, positionals) = parseFlagsAndPositionals(cmdArgs)
            val id = positionals.firstOrNull() ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "Usage: tasks rm <id> --confirm-title <title>")
            val ok = service.deleteTask(id, confirmTitle = flags["confirm-title"], requireConfirm = flags.containsKey("confirm-title"))
            if (jsonOutput) emitOk(buildJsonObject { put("deleted", ok); put("id", id) })
            else println("Deleted $id: $ok")
        }

        "convert" -> runBlocking {
            val (flags, positionals) = parseFlagsAndPositionals(cmdArgs)
            val id = positionals.firstOrNull() ?: throw TaskUtilException(ErrorCode.USAGE_ERROR, "Usage: tasks convert <id>")
            val converted = service.convertTask(id, flags["dry-run"] == "true")
            if (jsonOutput) emitOk(buildJsonObject { put("task", prettyJson.encodeToJsonElement(converted)) })
            else println("Converted [${converted.stableId ?: converted.id}] -> ${converted.source.relativePath}")
        }

        "lint" -> runBlocking {
            val line = cmdArgs.joinToString(" ").trim()
            if (line.isEmpty()) throw TaskUtilException(ErrorCode.USAGE_ERROR, "Usage: tasks lint \"- [ ] ...\"")
            val res = service.lintTask(listOf(line))
            if (jsonOutput) emitOk(buildJsonObject { put("results", prettyJson.encodeToJsonElement(res)) })
            else res.forEach { println("valid=${it.valid} title=${it.parsed_title} errors=${it.errors}") }
        }

        "kanban" -> runBlocking {
            val flags = parseFlags(cmdArgs)
            val groupBy = KanbanGroupBy.fromString(flags["by"])
            val columns = service.buildKanban(groupBy, projectFilter = flags["project"], forceRefresh = true)
            if (jsonOutput) {
                emitOk(buildJsonObject { put("columns", prettyJson.encodeToJsonElement(columns)) })
            } else {
                columns.forEach { col ->
                    println("=== ${col.title} (${col.tasks.size}) ===")
                    col.tasks.take(15).forEach { t ->
                        val due = t.dueDate?.let { " 📅 $it" } ?: ""
                        val proj = t.project?.let { " [[$it]]" } ?: ""
                        println("  • ${t.title}$proj$due  (${t.id})")
                    }
                    if (col.tasks.size > 15) println("  ... and ${col.tasks.size - 15} more")
                    println()
                }
            }
        }

        "calendar" -> runBlocking {
            val flags = parseFlags(cmdArgs)
            val dateFlag = flags["date"]?.let { LocalDate.parse(it) }
            val monthFlag = flags["month"]?.let { YearMonth.parse(it) } ?: YearMonth.now()
            val start = dateFlag ?: monthFlag.atDay(1)
            val end = dateFlag ?: monthFlag.atEndOfMonth()
            val agenda = service.getCalendarAgenda(start, end, forceRefresh = true)
            if (jsonOutput) {
                emitOk(buildJsonObject { put("agenda", prettyJson.encodeToJsonElement(agenda)) })
            } else {
                println("Calendar Agenda ($start .. $end):")
                agenda.filter { it.tasks.isNotEmpty() }.forEach { day ->
                    println("  ${day.date}:")
                    day.tasks.forEach { t ->
                        println("    [${t.status.checkboxChar}] ${t.title} (${t.id})")
                    }
                }
            }
        }

        else -> throw TaskUtilException(ErrorCode.USAGE_ERROR, "Unknown command: $cmd")
    }
}

private fun emitOk(fields: JsonObject) {
    val map = linkedMapOf<String, JsonElement>("ok" to JsonPrimitive(true))
    map.putAll(fields)
    println(prettyJson.encodeToString(JsonObject(map)))
}

private fun parsePropAssignments(rawList: List<String>): Map<String, JsonElement> {
    val map = linkedMapOf<String, JsonElement>()
    for (entry in rawList) {
        val eq = entry.indexOf('=')
        if (eq <= 0) continue
        val k = entry.substring(0, eq).trim()
        val v = entry.substring(eq + 1).trim()
        val elem: JsonElement = when {
            v.equals("true", true) -> JsonPrimitive(true)
            v.equals("false", true) -> JsonPrimitive(false)
            v.toLongOrNull() != null -> JsonPrimitive(v.toLong())
            v.toDoubleOrNull() != null -> JsonPrimitive(v.toDouble())
            else -> JsonPrimitive(v.removeSurrounding("\""))
        }
        map[k] = elem
    }
    return map
}

private fun printTaskList(tasks: List<TaskItem>) {
    if (tasks.isEmpty()) {
        println("No matching tasks.")
        return
    }
    tasks.forEach { t ->
        val mark = t.status.checkboxChar
        val prio = t.priority.emoji?.let { " $it" } ?: ""
        val due = t.dueDate?.let { " 📅 $it" } ?: ""
        val proj = t.project?.let { " [[$it]]" } ?: ""
        val kind = if (t.isYaml) "yaml" else "inline"
        println("[$mark] ${t.title}$prio$proj$due  [$kind: ${t.stableId ?: t.id}]")
    }
}

private data class GlobalOptions(
    val vaultPath: String?,
    val jsonOutput: Boolean,
    val remainingArgs: List<String>
)

private fun parseGlobalOptions(args: Array<String>): GlobalOptions {
    var vault: String? = null
    var jsonOut = false
    val rest = mutableListOf<String>()
    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--vault", "-v" -> if (i + 1 < args.size) vault = args[++i]
            "--json" -> jsonOut = true
            else -> rest.add(args[i])
        }
        i++
    }
    return GlobalOptions(vault, jsonOut, rest)
}

private fun parseFlags(args: List<String>): Map<String, String> = parseFlagsAndPositionals(args).first

private fun parseFlagsAndPositionals(args: List<String>): Pair<Map<String, String>, List<String>> {
    val (flags, pos, _) = parseFlagsMultiAndPositionals(args)
    return flags to pos
}

private val BOOLEAN_FLAGS = setOf(
    "assign-id", "upsert", "include-body", "dry-run", "counts", "open-only", "clear-parent", "json"
)

private fun parseFlagsMultiAndPositionals(args: List<String>): Triple<Map<String, String>, List<String>, Map<String, List<String>>> {
    val flags = mutableMapOf<String, String>()
    val multi = mutableMapOf<String, MutableList<String>>()
    val positionals = mutableListOf<String>()
    var i = 0
    while (i < args.size) {
        val arg = args[i]
        if (arg.startsWith("--")) {
            val raw = arg.removePrefix("--")
            val eqIdx = raw.indexOf('=')
            val key: String
            val valStr: String
            if (eqIdx > 0) {
                key = raw.substring(0, eqIdx)
                valStr = raw.substring(eqIdx + 1)
            } else if (raw in BOOLEAN_FLAGS) {
                key = raw
                valStr = "true"
            } else {
                key = raw
                valStr = if (i + 1 < args.size && !args[i + 1].startsWith("--")) args[++i] else "true"
            }
            flags[key] = valStr
            multi.getOrPut(key) { mutableListOf() }.add(valStr)
        } else {
            positionals.add(arg)
        }
        i++
    }
    return Triple(flags, positionals, multi)
}

private fun resolveVaultPath(explicit: String?): Path {
    if (!explicit.isNullOrBlank()) return Paths.get(explicit).toAbsolutePath().normalize()
    val env = System.getenv("TASKUTIL_VAULT") ?: System.getenv("TASKFORGE_VAULT")
    if (!env.isNullOrBlank()) return Paths.get(env).toAbsolutePath().normalize()
    return Paths.get("").toAbsolutePath().normalize()
}

private fun printHelp() {
    println(
        """
        tasks - TaskUtil CLI & MCP Server

        Usage:
          tasks [--vault <path>] [--json] <command> [options]

        Commands:
          query      '<expr>' [--space <id>] [--limit N] [--offset N] [--include-body]
          list|ls    [--space <id>] [--view today|overdue|upcoming|inbox|all] [--status ...] [--project ...]
          add        <title-or-quick-expr> [--due ...] [--assign-id] [--id <ref>] [--upsert] [--set-prop k=v] [--space <id>] [--inline <rel.md>]
          get        <id>
          edit       <id> [--status ...] [--due ...|clear] [--set-prop k=v] [--add-tag ...] [--skip-occurrence] [--if-hash <h>] [--log "..."]
          done       <id>
          archive    <id>
          rm         <id> [--confirm-title "..."]
          convert    <id> [--dry-run]
          spaces     [--counts]
          dialect    Show resolved vault dialect
          doctor     Report vault health and quarantine status
          settings   init [--preset auto|taskutil|legacy] | doctor
          lint       "<inline task line>"
          projects   List TaskUtil projects and areas
          kanban     [--by status|project] [--project ...]
          calendar   [--month YYYY-MM] [--date YYYY-MM-DD]
          mcp        Start stdio JSON-RPC 2.0 MCP server (48+ tools)
        """.trimIndent()
    )
}
