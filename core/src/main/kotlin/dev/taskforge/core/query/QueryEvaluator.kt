package dev.taskforge.core.query

import dev.taskforge.core.config.VaultDialect
import dev.taskforge.core.model.ErrorCode
import dev.taskforge.core.model.OnCompletionAction
import dev.taskforge.core.model.RecurrenceFrequency
import dev.taskforge.core.model.TaskForgeException
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.model.TaskPriority
import dev.taskforge.core.model.TaskSource
import dev.taskforge.core.model.TaskStatus
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalTime

class TaskCorpusContext(
    val tasks: List<TaskItem>,
    val today: LocalDate = LocalDate.now(),
    val dialect: VaultDialect = VaultDialect.taskForgeDefaultPreset()
) {
    val byAnyId: Map<String, TaskItem>
    val childrenByParentKey: Map<String, List<TaskItem>>
    val dependentsByTargetId: Map<String, List<TaskItem>>

    init {
        val idMap = HashMap<String, TaskItem>(tasks.size * 2)
        val childMap = HashMap<String, MutableList<TaskItem>>()
        val depMap = HashMap<String, MutableList<TaskItem>>()

        for (t in tasks) {
            idMap[t.id] = t
            t.stableId?.let { idMap[it] = t }
            idMap[t.title.lowercase()] = t
        }

        for (t in tasks) {
            val pKey = t.parentId ?: t.parent?.lowercase()
            if (pKey != null) {
                childMap.getOrPut(pKey) { mutableListOf() }.add(t)
                idMap[pKey]?.let { parentTask ->
                    childMap.getOrPut(parentTask.id) { mutableListOf() }.add(t)
                    parentTask.stableId?.let { childMap.getOrPut(it) { mutableListOf() }.add(t) }
                }
            }
            for (dep in t.dependsOn) {
                depMap.getOrPut(dep) { mutableListOf() }.add(t)
                idMap[dep]?.let { target ->
                    depMap.getOrPut(target.id) { mutableListOf() }.add(t)
                    target.stableId?.let { depMap.getOrPut(it) { mutableListOf() }.add(t) }
                }
            }
        }

        byAnyId = idMap
        childrenByParentKey = childMap
        dependentsByTargetId = depMap
    }

    fun childrenOf(task: TaskItem): List<TaskItem> {
        val list = mutableListOf<TaskItem>()
        childrenByParentKey[task.id]?.let { list.addAll(it) }
        task.stableId?.let { childrenByParentKey[it]?.let { c -> list.addAll(c) } }
        return list.distinctBy { it.id }
    }

    fun parentOf(task: TaskItem): TaskItem? {
        return task.parentId?.let { byAnyId[it] }
            ?: task.parent?.let { byAnyId[it] ?: byAnyId[it.lowercase()] }
    }

    fun dependentsOf(task: TaskItem): List<TaskItem> {
        val list = mutableListOf<TaskItem>()
        dependentsByTargetId[task.id]?.let { list.addAll(it) }
        task.stableId?.let { dependentsByTargetId[it]?.let { d -> list.addAll(d) } }
        return list.distinctBy { it.id }
    }

    fun isTaskBlocked(task: TaskItem): Boolean {
        if (task.status == TaskStatus.BLOCKED) return true
        return task.dependsOn.any { depRef ->
            val target = byAnyId[depRef]
            target != null && !target.status.isTerminal
        }
    }
}

object QueryEvaluator {

    private val DIACRITICS_REGEX = Regex("\\p{M}+")

    fun filter(tasks: List<TaskItem>, query: String, today: LocalDate = LocalDate.now(), dialect: VaultDialect = VaultDialect.taskForgeDefaultPreset()): List<TaskItem> {
        val expr = QueryParser.parse(query) ?: return tasks
        val ctx = TaskCorpusContext(tasks, today, dialect)
        return tasks.filter { matches(it, expr, ctx) }
    }

    fun matches(task: TaskItem, expr: QueryExpr, ctx: TaskCorpusContext): Boolean {
        return when (expr) {
            is QueryExpr.And -> matches(task, expr.left, ctx) && matches(task, expr.right, ctx)
            is QueryExpr.Or -> matches(task, expr.left, ctx) || matches(task, expr.right, ctx)
            is QueryExpr.Not -> !matches(task, expr.inner, ctx)
            is QueryExpr.Predicate -> matchesPredicate(task, expr.token, expr.rawValue, ctx)
        }
    }

    fun validatePredicate(token: String, rawValue: String) {
        when (token) {
            "status" -> {
                val v = rawValue.removePrefix("!")
                if (v.lowercase() !in setOf("open", "closed") && TaskStatus.fromAny(v) == null) {
                    throw TaskForgeException(ErrorCode.INVALID_QUERY, "Invalid status value '$rawValue'")
                }
            }
            "priority" -> {
                val v = rawValue.removePrefix("!").removePrefix(">=").removePrefix("<=").removePrefix(">").removePrefix("<")
                if (TaskPriority.fromStringOrNull(v) == null) {
                    throw TaskForgeException(ErrorCode.INVALID_QUERY, "Invalid priority value '$rawValue'")
                }
            }
            "overdue", "pending", "recurring", "recurrence-weekday", "recurrence-based-on-completion",
            "subtask", "has-subtasks", "parent-complete", "parent-open",
            "all-subtasks-complete", "any-subtask-open", "blocking", "has-dependents",
            "blocked", "has-deps", "action-item" -> parseBoolStrict(rawValue, token)
            "daily-note" -> {
                if (rawValue.lowercase() !in setOf("true", "false", "today", "!today")) {
                    throw TaskForgeException(ErrorCode.INVALID_QUERY, "Invalid daily-note value '$rawValue'")
                }
            }
            "due", "created", "completed", "modified", "cancelled", "happens" -> validateDateExpr(rawValue, allowPending = false)
            "scheduled", "start" -> validateDateExpr(rawValue, allowPending = true)
            "duetime", "scheduledtime", "starttime" -> {
                if ((!rawValue.startsWith("<") && !rawValue.startsWith(">")) ||
                    runCatching { LocalTime.parse(rawValue.drop(1)) }.isFailure
                ) {
                    throw TaskForgeException(ErrorCode.INVALID_QUERY, "Time filter '$token:' expects <HH:MM or >HH:MM (got '$rawValue')")
                }
            }
            "recurrence-interval" -> {
                val n = rawValue.toIntOrNull()
                if (n == null || n <= 0) throw TaskForgeException(ErrorCode.INVALID_QUERY, "Invalid recurrence-interval '$rawValue'")
            }
            "recurs" -> {
                if (rawValue.lowercase() !in setOf("daily", "weekly", "monthly", "yearly")) {
                    throw TaskForgeException(ErrorCode.INVALID_QUERY, "Invalid recurs unit '$rawValue'")
                }
            }
            "recurrence-basis" -> {
                if (rawValue.lowercase() !in setOf("due", "scheduled", "start")) {
                    throw TaskForgeException(ErrorCode.INVALID_QUERY, "Invalid recurrence-basis '$rawValue'")
                }
            }
            "oncompletion" -> {
                val v = rawValue.removePrefix("!").lowercase()
                if (v !in setOf("keep", "delete", "archive")) {
                    throw TaskForgeException(ErrorCode.INVALID_QUERY, "Invalid oncompletion value '$rawValue'")
                }
            }
            "source" -> {
                val v = rawValue.removePrefix("!").lowercase()
                if (v !in setOf("inline", "tasknotes", "yaml")) {
                    throw TaskForgeException(ErrorCode.INVALID_QUERY, "Invalid source value '$rawValue'")
                }
            }
        }
    }

    private fun matchesPredicate(task: TaskItem, token: String, rawValue: String, ctx: TaskCorpusContext): Boolean {
        val today = ctx.today
        return when (token) {
            "status" -> {
                val neg = rawValue.startsWith("!")
                val v = rawValue.removePrefix("!").lowercase()
                val res = when (v) {
                    "open" -> !task.status.isTerminal
                    "closed" -> task.status.isTerminal
                    else -> task.status == TaskStatus.fromAny(v)
                }
                if (neg) !res else res
            }
            "priority" -> matchPriority(task.priority, rawValue)
            "due" -> matchDateExpr(task.dueDate, rawValue, today, allowPending = false)
            "overdue" -> {
                val want = parseBoolStrict(rawValue, token)
                val isOverdue = !task.status.isTerminal && task.dueDate != null &&
                    (if (ctx.dialect.overdueOnDueDate) task.dueDate <= today.toString() else task.dueDate < today.toString())
                isOverdue == want
            }
            "scheduled" -> matchDateExpr(task.scheduledDate, rawValue, today, allowPending = true)
            "start" -> matchDateExpr(task.startDate, rawValue, today, allowPending = true)
            "pending" -> {
                val want = parseBoolStrict(rawValue, token)
                val todayStr = today.toString()
                val isPending = (task.scheduledDate != null && task.scheduledDate <= todayStr) ||
                    (task.startDate != null && task.startDate <= todayStr)
                isPending == want
            }
            "created" -> matchDateExpr(task.createdAt?.take(10), rawValue, today, allowPending = false)
            "completed" -> {
                val dates = (listOfNotNull(task.completedAt?.take(10)) + task.completeInstances.map { it.take(10) }).distinct()
                if (dates.isEmpty()) matchDateExpr(null, rawValue, today, allowPending = false)
                else dates.any { matchDateExpr(it, rawValue, today, allowPending = false) }
            }
            "modified" -> matchDateExpr(task.modifiedAt?.take(10), rawValue, today, allowPending = false)
            "cancelled" -> matchDateExpr(task.cancelledAt?.take(10), rawValue, today, allowPending = false)
            "happens" -> matchDateExpr(task.happensDate, rawValue, today, allowPending = false)
            "duetime" -> matchTime(task.dueTime, rawValue)
            "scheduledtime" -> matchTime(task.scheduledTime, rawValue)
            "starttime" -> matchTime(task.startTime, rawValue)
            "tag" -> matchTokenList(task.tags, rawValue)
            "context" -> matchTokenList(task.contexts, rawValue)
            "project" -> matchTokenList(task.effectiveProjects, rawValue)
            "text" -> matchText(task.title, task.description, rawValue)
            "desc" -> {
                val neg = rawValue.startsWith("!")
                val needle = rawValue.removePrefix("!")
                val matched = task.description?.contains(needle, ignoreCase = true) == true
                if (neg) !matched else matched
            }
            "file" -> {
                val basename = task.source.relativePath.substringAfterLast('/').removeSuffix(".md")
                matchStringPattern(basename, rawValue)
            }
            "path" -> matchStringPattern(task.source.relativePath, rawValue)
            "recurring" -> (task.recurrence != null) == parseBoolStrict(rawValue, token)
            "recurs" -> task.recurrence?.frequency?.name?.equals(rawValue, ignoreCase = true) == true
            "recurrence-interval" -> task.recurrence?.interval == rawValue.toIntOrNull()
            "recurrence-basis" -> task.recurrence?.basis.equals(rawValue, ignoreCase = true)
            "recurrence-weekday" -> (task.recurrence?.weekdays?.isNotEmpty() == true) == parseBoolStrict(rawValue, token)
            "recurrence-based-on-completion" -> (task.recurrence?.basedOnCompletion == true) == parseBoolStrict(rawValue, token)
            "subtask" -> (task.parent != null || task.parentId != null) == parseBoolStrict(rawValue, token)
            "has-subtasks" -> ctx.childrenOf(task).isNotEmpty() == parseBoolStrict(rawValue, token)
            "parent-complete" -> (ctx.parentOf(task)?.status?.isTerminal == true) == parseBoolStrict(rawValue, token)
            "parent-open" -> (ctx.parentOf(task)?.status?.isTerminal == false) == parseBoolStrict(rawValue, token)
            "all-subtasks-complete" -> {
                val kids = ctx.childrenOf(task)
                val allDone = kids.isNotEmpty() && kids.all { it.status.isTerminal }
                allDone == parseBoolStrict(rawValue, token)
            }
            "any-subtask-open" -> {
                val anyOpen = ctx.childrenOf(task).any { !it.status.isTerminal }
                anyOpen == parseBoolStrict(rawValue, token)
            }
            "blocking" -> ctx.dependentsOf(task).any { !it.status.isTerminal } == parseBoolStrict(rawValue, token)
            "has-dependents" -> ctx.dependentsOf(task).isNotEmpty() == parseBoolStrict(rawValue, token)
            "blocked" -> ctx.isTaskBlocked(task) == parseBoolStrict(rawValue, token)
            "has-deps" -> task.dependsOn.isNotEmpty() == parseBoolStrict(rawValue, token)
            "daily-note" -> {
                val basename = task.source.relativePath.substringAfterLast('/').removeSuffix(".md")
                val isDaily = Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(basename)
                val isTodayNote = basename == today.toString()
                when (rawValue.lowercase()) {
                    "true" -> isDaily
                    "false" -> !isDaily
                    "today" -> isTodayNote
                    "!today" -> !isTodayNote
                    else -> false
                }
            }
            "oncompletion" -> {
                val neg = rawValue.startsWith("!")
                val target = OnCompletionAction.fromString(rawValue.removePrefix("!"))
                val matched = task.onCompletion == target
                if (neg) !matched else matched
            }
            "source" -> {
                val neg = rawValue.startsWith("!")
                val v = rawValue.removePrefix("!").lowercase()
                val matched = when (v) {
                    "inline" -> task.isInline
                    "tasknotes", "yaml" -> task.isYaml
                    else -> false
                }
                if (neg) !matched else matched
            }
            "prop" -> matchPropExpr(task.props, rawValue, today)
            "note-prop" -> matchPropExpr(task.noteProps, rawValue, today)
            "id", "stable_id" -> {
                val neg = rawValue.startsWith("!")
                val v = rawValue.removePrefix("!")
                val matched = task.id == v || task.stableId == v || task.id.startsWith(v) || (task.stableId?.startsWith(v) == true)
                if (neg) !matched else matched
            }
            "action-item" -> {
                val isAction = task.meetingEvent != null || task.meetingSeries != null || task.meetingDate != null
                isAction == parseBoolStrict(rawValue, token)
            }
            "meeting" -> {
                val fields = listOfNotNull(
                    task.meetingEvent,
                    task.meetingSeries,
                    task.source.relativePath.substringAfterLast('/').removeSuffix(".md").takeIf { task.meetingEvent != null },
                    task.source.relativePath.takeIf { task.meetingEvent != null }
                )
                matchTokenList(fields, rawValue)
            }
            else -> false
        }
    }

    private fun matchPriority(prio: TaskPriority, raw: String): Boolean {
        return when {
            raw.startsWith("!") -> prio != TaskPriority.fromString(raw.drop(1))
            raw.startsWith(">=") -> prio.sortRank >= TaskPriority.fromString(raw.drop(2)).sortRank
            raw.startsWith("<=") -> prio.sortRank <= TaskPriority.fromString(raw.drop(2)).sortRank
            raw.startsWith(">") -> prio.sortRank > TaskPriority.fromString(raw.drop(1)).sortRank
            raw.startsWith("<") -> prio.sortRank < TaskPriority.fromString(raw.drop(1)).sortRank
            else -> prio == TaskPriority.fromString(raw)
        }
    }

    private fun validateDateExpr(raw: String, allowPending: Boolean) {
        val v = raw.removePrefix("!").lowercase()
        if (v in setOf("today", "tomorrow", "before-today", "after-today", "none", "any")) return
        if (allowPending && v == "pending") return
        if (Regex("^<next\\d+d$").matches(v) || Regex("^<prev\\d+d$").matches(v)) return
        if (Regex("^[+-]?\\d+d\\.\\.[+-]?\\d+d$").matches(v)) return
        if (Regex("^[+-]\\d+d$").matches(v)) return
        val datePart = v.removePrefix("<=").removePrefix(">=").removePrefix("<").removePrefix(">")
        if (runCatching { LocalDate.parse(datePart) }.isSuccess) return
        throw TaskForgeException(ErrorCode.INVALID_QUERY, "Invalid date expression '$raw'")
    }

    private fun matchDateExpr(dateStr: String?, raw: String, today: LocalDate, allowPending: Boolean): Boolean {
        val neg = raw.startsWith("!")
        val v = raw.removePrefix("!").lowercase()
        val parsed = dateStr?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

        val res = when {
            v == "none" -> parsed == null
            v == "any" -> parsed != null
            v == "today" -> parsed == today
            v == "tomorrow" -> parsed == today.plusDays(1)
            v == "before-today" -> parsed != null && parsed.isBefore(today)
            v == "after-today" -> parsed != null && parsed.isAfter(today)
            allowPending && v == "pending" -> parsed != null && !parsed.isAfter(today)
            v.startsWith("<next") && v.endsWith("d") -> {
                val n = v.removePrefix("<next").removeSuffix("d").toLongOrNull() ?: 0L
                parsed != null && !parsed.isBefore(today) && parsed.isBefore(today.plusDays(n + 1))
            }
            v.startsWith("<prev") && v.endsWith("d") -> {
                val n = v.removePrefix("<prev").removeSuffix("d").toLongOrNull() ?: 0L
                parsed != null && !parsed.isAfter(today) && !parsed.isBefore(today.minusDays(n))
            }
            v.contains("..") -> {
                val parts = v.split("..", limit = 2)
                val start = resolveOffsetDays(parts[0], today)
                val end = resolveOffsetDays(parts[1], today)
                parsed != null && start != null && end != null && !parsed.isBefore(start) && !parsed.isAfter(end)
            }
            Regex("^[+-]\\d+d$").matches(v) -> {
                val target = resolveOffsetDays(v, today)
                parsed != null && parsed == target
            }
            v.startsWith("<=") -> parsed != null && !parsed.isAfter(LocalDate.parse(v.drop(2)))
            v.startsWith(">=") -> parsed != null && !parsed.isBefore(LocalDate.parse(v.drop(2)))
            v.startsWith("<") -> parsed != null && parsed.isBefore(LocalDate.parse(v.drop(1)))
            v.startsWith(">") -> parsed != null && parsed.isAfter(LocalDate.parse(v.drop(1)))
            else -> parsed != null && parsed == LocalDate.parse(v)
        }
        return if (neg) !res else res
    }

    private fun resolveOffsetDays(tok: String, today: LocalDate): LocalDate? {
        if (!tok.endsWith("d")) return null
        val num = tok.removeSuffix("d").removePrefix("+").toLongOrNull() ?: return null
        return today.plusDays(num)
    }

    private fun matchTime(timeStr: String?, raw: String): Boolean {
        val t = timeStr?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return false
        val target = LocalTime.parse(raw.drop(1))
        return if (raw.startsWith("<")) t.isBefore(target) else t.isAfter(target)
    }

    private fun matchTokenList(values: List<String>, raw: String): Boolean {
        val neg = raw.startsWith("!")
        val v = raw.removePrefix("!")
        val foldedValues = values.map { foldAccents(it) }
        val res = when {
            v.equals("none", ignoreCase = true) -> values.isEmpty()
            v.equals("any", ignoreCase = true) -> values.isNotEmpty()
            v.startsWith("~") -> {
                val sub = foldAccents(v.drop(1))
                foldedValues.any { it.contains(sub) }
            }
            v.startsWith("=") -> {
                val exact = foldAccents(v.drop(1))
                foldedValues.size == 1 && foldedValues.first() == exact
            }
            else -> {
                val target = foldAccents(v)
                foldedValues.any { it == target || it.startsWith("$target/") }
            }
        }
        return if (neg) !res else res
    }

    private fun matchText(title: String, desc: String?, raw: String): Boolean {
        val neg = raw.startsWith("!")
        val v = raw.removePrefix("!")
        val res = when {
            v.startsWith("=") -> title.equals(v.drop(1), ignoreCase = true)
            v.startsWith("^") -> title.startsWith(v.drop(1), ignoreCase = true)
            v.startsWith("$") -> title.endsWith(v.drop(1), ignoreCase = true)
            else -> title.contains(v, ignoreCase = true) || (desc?.contains(v, ignoreCase = true) == true)
        }
        return if (neg) !res else res
    }

    private fun matchStringPattern(value: String, raw: String): Boolean {
        val neg = raw.startsWith("!")
        val v = raw.removePrefix("!")
        val res = when {
            v.startsWith("=") -> value.equals(v.drop(1), ignoreCase = true)
            v.startsWith("^") -> value.startsWith(v.drop(1), ignoreCase = true)
            v.startsWith("$") -> value.endsWith(v.drop(1), ignoreCase = true)
            v.startsWith("~") -> value.contains(v.drop(1), ignoreCase = true)
            else -> value.contains(v, ignoreCase = true)
        }
        return if (neg) !res else res
    }

    private fun matchPropExpr(props: Map<String, JsonElement>, raw: String, today: LocalDate): Boolean {
        val (key, op, rhs) = parsePropOp(raw)
        val actual = props[key]
        if (op == null) return actual != null && actual !is JsonNull
        if (actual == null || actual is JsonNull) return op == "!="

        return when (op) {
            "=" -> matchPropValue(actual, rhs, today, exact = true)
            "!=" -> !matchPropValue(actual, rhs, today, exact = true)
            "~" -> matchPropValue(actual, rhs, today, exact = false)
            ">=", "<=", ">", "<" -> comparePropOrdered(actual, op, rhs, today)
            else -> false
        }
    }

    private fun parsePropOp(raw: String): Triple<String, String?, String> {
        val ops = listOf("!=", ">=", "<=", "=", "~", ">", "<")
        // Support quoted key: "due date"=soon
        val keyEndQuote = if (raw.startsWith('"')) raw.indexOf('"', 1) else -1
        val searchFrom = if (keyEndQuote > 0) keyEndQuote + 1 else 0
        var bestIdx = Int.MAX_VALUE
        var bestOp: String? = null
        for (op in ops) {
            val idx = raw.indexOf(op, searchFrom)
            if (idx >= searchFrom && idx < bestIdx) {
                bestIdx = idx
                bestOp = op
            }
        }
        if (bestOp == null) {
            val k = raw.trim().removeSurrounding("\"")
            return Triple(k, null, "")
        }
        val key = raw.substring(0, bestIdx).trim().removeSurrounding("\"")
        val rhs = raw.substring(bestIdx + bestOp.length).trim()
        return Triple(key, bestOp, rhs)
    }

    private fun matchPropValue(actual: JsonElement, rhs: String, today: LocalDate, exact: Boolean): Boolean {
        val listOpMatch = Regex("^(any|all|none)\\((.*)\\)$", RegexOption.IGNORE_CASE).matchEntire(rhs)
        if (listOpMatch != null) {
            val mode = listOpMatch.groupValues[1].lowercase()
            val items = listOpMatch.groupValues[2].split(',').map { it.trim().removeSurrounding("\"") }.filter { it.isNotEmpty() }
            val actualItems = when (actual) {
                is JsonArray -> actual.map { (it as? JsonPrimitive)?.content ?: it.toString() }
                is JsonPrimitive -> listOf(actual.content)
                else -> emptyList()
            }
            return when (mode) {
                "any" -> items.any { want -> actualItems.any { it.equals(want, ignoreCase = true) } }
                "all" -> items.all { want -> actualItems.any { it.equals(want, ignoreCase = true) } }
                "none" -> items.none { want -> actualItems.any { it.equals(want, ignoreCase = true) } }
                else -> false
            }
        }

        val cleanRhs = rhs.removeSurrounding("\"")
        if (actual is JsonArray) {
            return actual.any { el ->
                val s = (el as? JsonPrimitive)?.content ?: el.toString()
                if (exact) s.equals(cleanRhs, ignoreCase = true) else s.contains(cleanRhs, ignoreCase = true)
            }
        }
        if (actual is JsonPrimitive) {
            if (actual.booleanOrNull != null && (cleanRhs.equals("true", true) || cleanRhs.equals("false", true))) {
                return actual.booleanOrNull == cleanRhs.toBooleanStrictOrNull()
            }
            return if (exact) actual.content.equals(cleanRhs, ignoreCase = true)
            else actual.content.contains(cleanRhs, ignoreCase = true)
        }
        return false
    }

    private fun comparePropOrdered(actual: JsonElement, op: String, rhs: String, today: LocalDate): Boolean {
        val prim = actual as? JsonPrimitive ?: return false
        val numActual = prim.doubleOrNull
        val numRhs = rhs.toDoubleOrNull()
        if (numActual != null && numRhs != null) {
            return when (op) {
                ">" -> numActual > numRhs
                "<" -> numActual < numRhs
                ">=" -> numActual >= numRhs
                "<=" -> numActual <= numRhs
                else -> false
            }
        }
        if (rhs.startsWith("next") && rhs.endsWith("d") && op == "<") {
            return matchDateExpr(prim.content, "<$rhs", today, allowPending = false)
        }
        if (rhs.startsWith("prev") && rhs.endsWith("d") && op == "<") {
            return matchDateExpr(prim.content, "<$rhs", today, allowPending = false)
        }
        val cmp = prim.content.compareTo(rhs.removeSurrounding("\""))
        return when (op) {
            ">" -> cmp > 0
            "<" -> cmp < 0
            ">=" -> cmp >= 0
            "<=" -> cmp <= 0
            else -> false
        }
    }

    private fun parseBoolStrict(raw: String, token: String): Boolean {
        return when (raw.lowercase()) {
            "true" -> true
            "false" -> false
            else -> throw TaskForgeException(ErrorCode.INVALID_QUERY, "Token '$token:' expects true or false (got '$raw')")
        }
    }

    private fun foldAccents(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(normalized, "")
            .lowercase()
            .replace("ł", "l")
            .replace("ø", "o")
            .replace("đ", "d")
            .replace("ß", "ss")
    }
}
