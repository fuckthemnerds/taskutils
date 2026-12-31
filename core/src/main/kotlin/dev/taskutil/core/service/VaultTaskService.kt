package dev.taskutil.core.service

import dev.taskutil.core.config.CustomPropertyDef
import dev.taskutil.core.config.DefaultSpaces
import dev.taskutil.core.config.LoadedVaultConfig
import dev.taskutil.core.config.SettingsHealth
import dev.taskutil.core.config.SpaceDefinition
import dev.taskutil.core.config.SpaceEvaluator
import dev.taskutil.core.config.SpaceSection
import dev.taskutil.core.config.SpaceValidationIssue
import dev.taskutil.core.config.SpaceValidator
import dev.taskutil.core.config.VaultConfigManager
import dev.taskutil.core.config.VaultDialect
import dev.taskutil.core.config.VaultSettings
import dev.taskutil.core.model.CalendarDayAgenda
import dev.taskutil.core.model.ErrorCode
import dev.taskutil.core.model.InlineFormatStyle
import dev.taskutil.core.model.KanbanColumn
import dev.taskutil.core.model.KanbanGroupBy
import dev.taskutil.core.model.NewTaskRequest
import dev.taskutil.core.model.OnCompletionAction
import dev.taskutil.core.model.ProjectItem
import dev.taskutil.core.model.TaskFilter
import dev.taskutil.core.model.TaskUtilException
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskMutation
import dev.taskutil.core.model.TaskSource
import dev.taskutil.core.model.TaskStatus
import dev.taskutil.core.parser.FrontmatterDocument
import dev.taskutil.core.parser.InlineTaskCodec
import dev.taskutil.core.parser.YamlTaskCodec
import dev.taskutil.core.query.QueryEvaluator
import dev.taskutil.core.query.TaskCorpusContext
import dev.taskutil.core.storage.VaultFileEntry
import dev.taskutil.core.storage.VaultStorageAdapter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.LocalDateTime

data class VaultSnapshot(
    val tasks: List<TaskItem>,
    val projects: List<ProjectItem>,
    val spaces: List<SpaceDefinition>,
    val dialect: VaultDialect,
    val settings: VaultSettings,
    val health: SettingsHealth,
    val properties: List<CustomPropertyDef>,
    val scannedFiles: Int
)

@Serializable
data class QueryTasksResult(
    val count: Int,
    val truncated: Boolean,
    val next_offset: Int? = null,
    val tasks: List<TaskItem>,
    val partial: Boolean = false
)

@Serializable
data class CompleteTaskResult(
    val task: TaskItem,
    val was_dependency_blocked: Boolean = false,
    val archived: Boolean = false,
    val deleted: Boolean = false
)

@Serializable
data class BulkOutcomeItem(
    val id: String,
    val ok: Boolean,
    val task: TaskItem? = null,
    val error: String? = null,
    val was_dependency_blocked: Boolean = false
)

@Serializable
data class BulkOperationResult(
    val dry_run: Boolean = false,
    val matched_count: Int,
    val matched_ids: List<String>,
    val applied_count: Int = 0,
    val outcomes: List<BulkOutcomeItem> = emptyList()
)

@Serializable
data class DoctorReport(
    val healthy: Boolean,
    val quarantined: Boolean,
    val quarantine_file: String? = null,
    val quarantine_reason: String? = null,
    val settings_present: Boolean,
    val dialect_preset: String,
    val spaces_count: Int,
    val tasks_count: Int,
    val projects_count: Int,
    val dangling_parents: List<String> = emptyList(),
    val dangling_dependencies: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

@Serializable
data class LintIssue(
    val line: String,
    val valid: Boolean,
    val errors: List<String> = emptyList(),
    val parsed_title: String? = null
)

class VaultTaskService(
    private val storage: VaultStorageAdapter
) {
    private data class CachedFileParse(
        val lastModifiedMillis: Long,
        val sizeBytes: Long,
        val contentDigest: String,
        val presetName: String,
        val tasks: List<TaskItem>,
        val project: ProjectItem?,
        val meetingLinks: Map<String, Triple<String, String, String>> = emptyMap()
    )

    val configManager = VaultConfigManager(storage)
    val noteService = VaultNoteService(storage)

    private val mutex = Mutex()
    private val fileCache = mutableMapOf<String, CachedFileParse>()
    private var latestSnapshot: VaultSnapshot = VaultSnapshot(
        tasks = emptyList(),
        projects = emptyList(),
        spaces = DefaultSpaces.all(),
        dialect = VaultDialect.taskUtilDefaultPreset(),
        settings = VaultSettings(),
        health = SettingsHealth.Healthy,
        properties = emptyList(),
        scannedFiles = 0
    )

    suspend fun refresh(): VaultSnapshot = mutex.withLock {
        refreshUnlocked()
    }

    private suspend fun refreshUnlocked(): VaultSnapshot {
        val entries = storage.listMarkdownFiles()
        val loadedConfig = configManager.loadState(hasLegacyFolderHint = null)
        val dialect = loadedConfig.dialect

        val activePaths = entries.mapTo(HashSet()) { it.relativePath }
        fileCache.keys.retainAll(activePaths)
        val nowMillis = System.currentTimeMillis()

        for (entry in entries) {
            if (VaultStorageAdapter.isIgnoredForTaskScan(
                    entry.relativePath,
                    dialect.excludedFolders,
                    dialect.excludedFilenamePatterns
                )
            ) {
                continue
            }
            val cached = fileCache[entry.relativePath]
            if (cached != null &&
                cached.presetName == dialect.presetName &&
                cached.lastModifiedMillis == entry.lastModifiedMillis &&
                cached.sizeBytes == entry.sizeBytes &&
                !isMetadataAmbiguous(entry, nowMillis)
            ) {
                continue
            }
            val content = storage.readText(entry.relativePath).orEmpty()
            val digest = sha256Hex(content)
            if (cached != null &&
                cached.presetName == dialect.presetName &&
                cached.contentDigest == digest
            ) {
                fileCache[entry.relativePath] = cached.copy(
                    lastModifiedMillis = entry.lastModifiedMillis,
                    sizeBytes = entry.sizeBytes
                )
                continue
            }
            val parsed = parseEntry(entry, dialect, content, digest)
            fileCache[entry.relativePath] = parsed
        }

        val rawTasks = mutableListOf<TaskItem>()
        val allProjects = mutableListOf<ProjectItem>()
        val meetingLinks = mutableMapOf<String, Triple<String, String, String>>() // taskTitle/path -> (event, series, date)

        for (entry in entries) {
            val parsed = fileCache[entry.relativePath] ?: continue
            rawTasks.addAll(parsed.tasks)
            parsed.project?.let { allProjects.add(it) }
            meetingLinks.putAll(parsed.meetingLinks)
        }

        // Resolve parentId, depth, and meeting action-item links
        val byRef = HashMap<String, TaskItem>(rawTasks.size * 2)
        for (t in rawTasks) {
            byRef[t.id] = t
            t.stableId?.let { byRef[it] = t }
            byRef[t.title.lowercase()] = t
            byRef[t.source.relativePath.removeSuffix(".md").lowercase()] = t
        }

        val resolvedTasks = rawTasks.map { t ->
            val resolvedParentId = t.parentId ?: t.parent?.let { p ->
                val pTask = byRef[p] ?: byRef[p.lowercase()]
                pTask?.stableId ?: pTask?.id
            }
            val computedDepth = if (t.depth > 0) t.depth else computeHierarchyDepth(t, byRef)
            val mLink = meetingLinks[t.title.lowercase()]
                ?: meetingLinks[t.source.relativePath.removeSuffix(".md").lowercase()]
            t.copy(
                parentId = resolvedParentId,
                depth = computedDepth,
                meetingEvent = t.meetingEvent ?: mLink?.first,
                meetingSeries = t.meetingSeries ?: mLink?.second,
                meetingDate = t.meetingDate ?: mLink?.third
            )
        }

        latestSnapshot = VaultSnapshot(
            tasks = resolvedTasks.sortedWith(TaskQueryEngine.defaultComparator()),
            projects = allProjects.sortedBy { it.name.lowercase() },
            spaces = loadedConfig.spaces,
            dialect = dialect,
            settings = loadedConfig.settings,
            health = loadedConfig.health,
            properties = loadedConfig.properties,
            scannedFiles = entries.size
        )
        return latestSnapshot
    }

    private fun computeHierarchyDepth(task: TaskItem, byRef: Map<String, TaskItem>): Int {
        var depth = 0
        var curr: TaskItem? = task
        val seen = HashSet<String>()
        while (curr != null && seen.add(curr.id) && depth < 16) {
            val p = curr.parentId ?: curr.parent ?: break
            val parentTask = byRef[p] ?: byRef[p.lowercase()] ?: break
            depth++
            curr = parentTask
        }
        return depth
    }

    suspend fun getSnapshot(forceRefresh: Boolean = false): VaultSnapshot {
        return if (forceRefresh || latestSnapshot.scannedFiles == 0) refresh() else latestSnapshot
    }

    private suspend fun getSnapshotUnlocked(forceRefresh: Boolean = false): VaultSnapshot {
        return if (forceRefresh || latestSnapshot.scannedFiles == 0) refreshUnlocked() else latestSnapshot
    }

    suspend fun ensureNotQuarantined(): VaultSnapshot {
        val snap = getSnapshot(forceRefresh = latestSnapshot.scannedFiles == 0)
        return checkNotQuarantined(snap)
    }

    private suspend fun ensureNotQuarantinedUnlocked(): VaultSnapshot {
        val snap = getSnapshotUnlocked(forceRefresh = latestSnapshot.scannedFiles == 0)
        return checkNotQuarantined(snap)
    }

    private fun checkNotQuarantined(snap: VaultSnapshot): VaultSnapshot {
        if (snap.health is SettingsHealth.Quarantined) {
            throw TaskUtilException(
                ErrorCode.SETTINGS_QUARANTINED,
                "Vault settings are quarantined: ${snap.health.reason}",
                hint = "Fix ${snap.health.filePath} and run `taskutil doctor`."
            )
        }
        return snap
    }

    suspend fun initializeVaultSettings(preset: String? = null): VaultSnapshot = mutex.withLock {
        configManager.initializeVaultSettings(preset)
        fileCache.clear()
        refreshUnlocked()
    }

    suspend fun resolveTask(ref: String, forceRefresh: Boolean = false): TaskItem {
        val snap = getSnapshot(forceRefresh)
        return resolveTaskInSnapshot(snap, ref)
    }

    private fun resolveTaskInSnapshot(snap: VaultSnapshot, ref: String): TaskItem {
        val trimmed = ref.trim()
        // 1. Exact stableId or exact id
        snap.tasks.firstOrNull { it.stableId == trimmed || it.id == trimmed }?.let { return it }

        // 2. Unique prefix match on stableId or id
        val prefixMatches = snap.tasks.filter {
            (it.stableId != null && it.stableId.startsWith(trimmed)) || it.id.startsWith(trimmed)
        }
        return when (prefixMatches.size) {
            1 -> prefixMatches.first()
            0 -> throw TaskUtilException(ErrorCode.NOT_FOUND, "Task not found: $ref")
            else -> throw TaskUtilException(
                ErrorCode.AMBIGUOUS_ID,
                "Ambiguous task id prefix '$ref' (${prefixMatches.size} matches)",
                hint = "Use a longer prefix or full id"
            )
        }
    }

    suspend fun getTaskById(id: String, forceRefresh: Boolean = false): TaskItem? {
        return runCatching { resolveTask(id, forceRefresh) }.getOrNull()
    }

    suspend fun listTasks(filter: TaskFilter = TaskFilter(), forceRefresh: Boolean = false): List<TaskItem> {
        val snapshot = getSnapshot(forceRefresh)
        return TaskQueryEngine.filterAndSort(snapshot.tasks, filter)
    }

    suspend fun queryTasks(
        query: String? = null,
        spaceId: String? = null,
        quickFilterIds: List<String> = emptyList(),
        sortBy: String = "due",
        limit: Int? = null,
        offset: Int = 0,
        includeBody: Boolean = false,
        forceRefresh: Boolean = false,
        today: LocalDate = LocalDate.now()
    ): QueryTasksResult {
        val snapshot = getSnapshot(forceRefresh)
        var working = snapshot.tasks

        if (!spaceId.isNullOrBlank()) {
            val space = snapshot.spaces.firstOrNull {
                it.id.equals(spaceId, ignoreCase = true) || it.slug.equals(spaceId, ignoreCase = true)
            } ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Space not found: $spaceId")
            working = SpaceEvaluator.evaluate(space, working, quickFilterIds.toSet(), today)
        }

        if (!query.isNullOrBlank()) {
            working = QueryEvaluator.filter(working, query, today, snapshot.dialect)
        }

        val sorted = when (sortBy.lowercase()) {
            "priority" -> working.sortedWith(compareByDescending<TaskItem> { it.priority.sortRank }.thenBy { it.dueDate ?: "9999-12-31" })
            "created" -> working.sortedByDescending { it.createdAt ?: "" }
            else -> working.sortedWith(TaskQueryEngine.defaultComparator(today.toString()))
        }

        val total = sorted.size
        val safeOffset = offset.coerceAtLeast(0)
        val afterOffset = if (safeOffset >= sorted.size) emptyList() else sorted.drop(safeOffset)
        val sliced = if (limit != null && limit >= 0) afterOffset.take(limit) else afterOffset
        val truncated = limit != null && safeOffset + sliced.size < total
        val nextOffset = if (truncated) safeOffset + sliced.size else null

        val projected = if (includeBody) sliced else sliced.map { it.copy(bodyMarkdown = "") }
        return QueryTasksResult(
            count = total,
            truncated = truncated,
            next_offset = nextOffset,
            tasks = projected
        )
    }

    suspend fun listProjects(forceRefresh: Boolean = false): List<ProjectItem> {
        return getSnapshot(forceRefresh).projects
    }

    suspend fun updateProjectIcon(projectName: String, icon: String?): Boolean {
        val project = getSnapshot().projects.firstOrNull {
            it.name.equals(projectName, ignoreCase = true)
        } ?: return false
        return updateProjectSettings(projectName, project.colorHex, icon)
    }

    suspend fun updateProjectSettings(
        projectName: String,
        colorHex: String?,
        icon: String?
    ): Boolean {
        val project = getSnapshot().projects.firstOrNull {
            it.name.equals(projectName, ignoreCase = true)
        } ?: return false
        val content = storage.readText(project.relativePath) ?: return false
        val doc = FrontmatterDocument.parse(content)
        val cleanColor = colorHex?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanColor != null) {
            doc.setScalar("color", FrontmatterDocument.formatScalarIfNeeded(cleanColor))
        } else {
            doc.removeKey("color")
        }
        val cleanIcon = icon?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanIcon != null) {
            doc.setScalar("icon", FrontmatterDocument.formatScalarIfNeeded(cleanIcon))
        } else {
            doc.removeKey("icon")
        }
        storage.writeText(project.relativePath, doc.render())
        refresh()
        return true
    }

    suspend fun buildKanban(
        groupBy: KanbanGroupBy = KanbanGroupBy.STATUS,
        projectFilter: String? = null,
        includeCompleted: Boolean = true,
        forceRefresh: Boolean = false
    ): List<KanbanColumn> {
        val snapshot = getSnapshot(forceRefresh)
        return TaskQueryEngine.buildKanban(
            tasks = snapshot.tasks,
            projects = snapshot.projects,
            groupBy = groupBy,
            projectFilter = projectFilter,
            includeCompleted = includeCompleted
        )
    }

    suspend fun getCalendarAgenda(
        startDate: LocalDate,
        endDate: LocalDate,
        forceRefresh: Boolean = false
    ): List<CalendarDayAgenda> {
        val snapshot = getSnapshot(forceRefresh)
        return TaskQueryEngine.buildCalendarAgenda(snapshot.tasks, startDate, endDate)
    }

    suspend fun createTask(
        request: NewTaskRequest,
        now: LocalDateTime = LocalDateTime.now()
    ): TaskItem = mutex.withLock {
        createTaskUnlocked(request, now)
    }

    private suspend fun createTaskUnlocked(
        request: NewTaskRequest,
        now: LocalDateTime = LocalDateTime.now()
    ): TaskItem {
        val snap = ensureNotQuarantinedUnlocked()
        val dialect = snap.dialect

        // Apply space add_recipe defaults if spaceId is provided
        val effectiveReq = if (!request.spaceId.isNullOrBlank()) {
            val sp = snap.spaces.firstOrNull {
                it.id.equals(request.spaceId, true) || it.slug.equals(request.spaceId, true)
            }
            if (sp != null) {
                request.copy(
                    tags = (sp.defaultTags + request.tags).distinct(),
                    contexts = (sp.defaultContexts + request.contexts).distinct(),
                    projects = (sp.defaultProjects + request.effectiveProjects).distinct(),
                    props = sp.defaultAdditionalProperties + request.props
                )
            } else request
        } else request

        if (!effectiveReq.explicitId.isNullOrBlank()) {
            val collision = snap.tasks.firstOrNull { it.stableId == effectiveReq.explicitId }
            if (collision != null) {
                throw TaskUtilException(
                    ErrorCode.USAGE_ERROR,
                    "Duplicate task id '${effectiveReq.explicitId}' already exists on '${collision.title}'"
                )
            }
        }

        val useInline = !effectiveReq.inlineFileRelativePath.isNullOrBlank() || !dialect.newTaskDefaults.useYamlNotesAsDefault
        if (useInline) {
            val targetInline = effectiveReq.inlineFileRelativePath?.trim()?.takeIf { it.isNotEmpty() }
                ?: dialect.newTaskDefaults.inlineFile
            validateWriteTarget(targetInline, dialect)
            val existing = storage.readText(targetInline).orEmpty()
            val newLine = InlineTaskCodec.formatNewLine(effectiveReq, now.toLocalDate(), dialect)
            val updatedContent = if (existing.isEmpty()) {
                "$newLine\n"
            } else if (existing.endsWith("\n")) {
                "$existing$newLine\n"
            } else {
                "$existing\n$newLine\n"
            }
            storage.writeText(targetInline, updatedContent)
            invalidateFile(targetInline)
            val refreshed = refreshUnlocked()
            return refreshed.tasks.lastOrNull {
                it.source is TaskSource.InlineLine &&
                    it.source.relativePath == targetInline &&
                    it.title == effectiveReq.title.trim()
            } ?: InlineTaskCodec.parseLine(targetInline, 1, newLine, dialect)!!
        }

        val targetFolder = dialect.yamlNotes.folder.trim('/')
        val baseName = YamlTaskCodec.sanitizeFileName(effectiveReq.title)
        val candidatePath = uniqueRelativePath("$targetFolder/$baseName.md")
        validateWriteTarget(candidatePath, dialect)

        val (id, content) = YamlTaskCodec.createNewTaskContent(effectiveReq, now, dialect)
        storage.writeText(candidatePath, content)
        invalidateFile(candidatePath)
        val refreshed = refreshUnlocked()
        return refreshed.tasks.firstOrNull { it.stableId == id || it.id == id || it.source.relativePath == candidatePath }
            ?: YamlTaskCodec.parseTask(candidatePath, content, dialect)!!
    }

    suspend fun upsertTask(
        explicitId: String,
        request: NewTaskRequest,
        now: LocalDateTime = LocalDateTime.now()
    ): TaskItem = mutex.withLock {
        val snap = ensureNotQuarantinedUnlocked()
        val existing = snap.tasks.firstOrNull { it.stableId == explicitId || it.id == explicitId }
        if (existing != null) {
            updateTaskUnlocked(
                existing.id,
                TaskMutation(
                    title = request.title,
                    priority = request.priority,
                    dueDate = request.dueDate,
                    scheduledDate = request.scheduledDate,
                    startDate = request.startDate,
                    projects = request.effectiveProjects.takeIf { it.isNotEmpty() },
                    contexts = request.contexts.takeIf { it.isNotEmpty() },
                    tags = request.tags.takeIf { it.isNotEmpty() },
                    description = request.description,
                    recurrence = request.recurrence,
                    reminderAt = request.reminderAt,
                    setProps = request.props
                ),
                now
            )
        } else {
            createTaskUnlocked(request.copy(explicitId = explicitId), now)
        }
    }

    suspend fun updateTask(
        taskId: String,
        mutation: TaskMutation,
        now: LocalDateTime = LocalDateTime.now(),
        deferRefresh: Boolean = false
    ): TaskItem = mutex.withLock {
        updateTaskUnlocked(taskId, mutation, now, deferRefresh)
    }

    private suspend fun updateTaskUnlocked(
        taskId: String,
        mutation: TaskMutation,
        now: LocalDateTime = LocalDateTime.now(),
        deferRefresh: Boolean = false
    ): TaskItem {
        val snap = ensureNotQuarantinedUnlocked()
        val dialect = snap.dialect
        val current = resolveTaskInSnapshot(snap, taskId)

        if (mutation.ifHash != null && current.contentHash != mutation.ifHash) {
            throw TaskUtilException(
                ErrorCode.IF_HASH_MISMATCH,
                "Task '$taskId' changed since read (expected hash ${mutation.ifHash}, actual ${current.contentHash})",
                hint = "Re-read with get_task and retry"
            )
        }

        if (!mutation.setId.isNullOrBlank()) {
            val collision = snap.tasks.firstOrNull { it.id != current.id && it.stableId == mutation.setId }
            if (collision != null) {
                throw TaskUtilException(ErrorCode.USAGE_ERROR, "Duplicate id '${mutation.setId}' on '${collision.title}'")
            }
        }

        val updated = when (val src = current.source) {
            is TaskSource.YamlFile -> {
                val existingContent = storage.readText(src.relativePath)
                    ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Task file missing: ${src.relativePath}")
                val updatedContent = YamlTaskCodec.applyMutation(existingContent, mutation, now, dialect)
                storage.writeText(src.relativePath, updatedContent)
                invalidateFile(src.relativePath)
                if (!deferRefresh) refreshUnlocked()
                YamlTaskCodec.parseTask(src.relativePath, updatedContent, dialect)!!
            }
            is TaskSource.InlineLine -> {
                val existingContent = storage.readText(src.relativePath)
                    ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Markdown file missing: ${src.relativePath}")
                val updatedLine = InlineTaskCodec.applyMutation(current, mutation, now.toLocalDate(), dialect)
                val updatedContent = InlineTaskCodec.replaceLineInFile(
                    fileContent = existingContent,
                    lineNumber = src.lineNumber,
                    expectedRawLine = src.rawLine,
                    newLine = updatedLine
                )
                storage.writeText(src.relativePath, updatedContent)
                invalidateFile(src.relativePath)
                if (!deferRefresh) refreshUnlocked()
                InlineTaskCodec.parseLine(src.relativePath, src.lineNumber, updatedLine, dialect)!!
            }
        }

        // Reopen parent if a subtask was reopened from terminal state
        if (mutation.status != null && !mutation.status.isTerminal && current.status.isTerminal) {
            val parentKey = current.parentId ?: current.parent
            if (parentKey != null) {
                val loaded = configManager.loadState()
                val prevStatusName = loaded.parentCascade[parentKey]
                if (prevStatusName != null) {
                    val refreshedSnap = getSnapshotUnlocked(forceRefresh = true)
                    val parentTask = runCatching { resolveTaskInSnapshot(refreshedSnap, parentKey) }.getOrNull()
                    if (parentTask != null && parentTask.status.isTerminal) {
                        val updatedCascade = loaded.parentCascade.toMutableMap().apply { remove(parentKey) }
                        configManager.saveParentCascade(updatedCascade)
                        updateTaskUnlocked(parentTask.id, TaskMutation(status = TaskStatus.fromYaml(prevStatusName)), now, deferRefresh)
                    }
                }
            }
        }

        return updated
    }

    suspend fun completeTask(
        taskId: String,
        now: LocalDateTime = LocalDateTime.now()
    ): TaskItem = completeTaskDetailed(taskId, now).task

    suspend fun completeTaskDetailed(
        taskId: String,
        now: LocalDateTime = LocalDateTime.now(),
        deferRefresh: Boolean = false
    ): CompleteTaskResult = mutex.withLock {
        completeTaskDetailedUnlocked(taskId, now, deferRefresh)
    }

    private suspend fun completeTaskDetailedUnlocked(
        taskId: String,
        now: LocalDateTime = LocalDateTime.now(),
        deferRefresh: Boolean = false
    ): CompleteTaskResult {
        val snap = ensureNotQuarantinedUnlocked()
        val dialect = snap.dialect
        val current = resolveTaskInSnapshot(snap, taskId)
        val ctx = TaskCorpusContext(snap.tasks, now.toLocalDate(), dialect)
        val wasBlocked = ctx.isTaskBlocked(current)

        val recurrence = current.recurrence
        if (recurrence != null) {
            val baseDate = if (recurrence.basedOnCompletion) {
                now.toLocalDate()
            } else {
                current.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: current.scheduledDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: current.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: now.toLocalDate()
            }
            val nextDue = recurrence.nextOccurrence(baseDate).toString()

            val nextTask = when (val src = current.source) {
                is TaskSource.YamlFile -> {
                    val mutation = TaskMutation(
                        status = TaskStatus.TODO,
                        dueDate = nextDue,
                        clearScheduledDate = dialect.removeScheduledDateOnRecurrence,
                        appendLogEntry = if (dialect.presetName == "legacy") {
                            "Completed occurrence (${now.toLocalDate()}), next due $nextDue"
                        } else null
                    )
                    val updatedContent = YamlTaskCodec.applyMutation(
                        storage.readText(src.relativePath)!!,
                        mutation,
                        now,
                        dialect
                    )
                    // Record occurrence in complete_instances
                    val doc = FrontmatterDocument.parse(updatedContent)
                    val ciKey = dialect.yamlNotes.fieldNames.completeInstances
                    val ci = doc.getList(ciKey).toMutableList()
                    val todayStr = now.toLocalDate().toString()
                    if (todayStr !in ci) ci.add(todayStr)
                    doc.setInlineList(ciKey, ci)
                    val finalContent = doc.render()
                    storage.writeText(src.relativePath, finalContent)
                    invalidateFile(src.relativePath)
                    if (!deferRefresh) refreshUnlocked()
                    YamlTaskCodec.parseTask(src.relativePath, finalContent, dialect)!!
                }
                is TaskSource.InlineLine -> {
                    val existingContent = storage.readText(src.relativePath)
                        ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Markdown file missing: ${src.relativePath}")
                    val completedLine = InlineTaskCodec.applyMutation(
                        existingTask = current,
                        mutation = TaskMutation(status = TaskStatus.DONE),
                        today = now.toLocalDate(),
                        dialect = dialect
                    )
                    val nextOpenLine = InlineTaskCodec.renderTaskLine(
                        prefix = " ".repeat(src.indentSpaces) + "- ",
                        task = current.copy(
                            status = TaskStatus.TODO,
                            dueDate = nextDue,
                            scheduledDate = if (dialect.removeScheduledDateOnRecurrence) null else current.scheduledDate,
                            completedAt = null,
                            cancelledAt = null,
                            source = src
                        )
                    )
                    val updatedContent = if (current.onCompletion == OnCompletionAction.DELETE) {
                        InlineTaskCodec.replaceLineInFile(existingContent, src.lineNumber, src.rawLine, nextOpenLine)
                    } else {
                        InlineTaskCodec.replaceLineInFile(
                            fileContent = existingContent,
                            lineNumber = src.lineNumber,
                            expectedRawLine = src.rawLine,
                            newLine = completedLine,
                            insertExtraLineBefore = nextOpenLine
                        )
                    }
                    storage.writeText(src.relativePath, updatedContent)
                    invalidateFile(src.relativePath)
                    if (!deferRefresh) refreshUnlocked()
                    InlineTaskCodec.parseLine(src.relativePath, src.lineNumber, nextOpenLine, dialect)!!
                }
            }
            return CompleteTaskResult(nextTask, was_dependency_blocked = wasBlocked)
        }

        // Non-recurring completion
        var resultTask = updateTaskUnlocked(taskId, TaskMutation(status = TaskStatus.DONE), now, deferRefresh = false)
        var archived = false
        var deleted = false

        when (current.onCompletion) {
            OnCompletionAction.ARCHIVE -> {
                resultTask = archiveTaskUnlocked(resultTask.id)
                archived = true
            }
            OnCompletionAction.DELETE -> {
                deleteTaskUnlocked(resultTask.id)
                deleted = true
            }
            OnCompletionAction.KEEP -> Unit
        }

        // Parent cascade check
        if (dialect.completeParentWithLastSubtask) {
            val parentKey = current.parentId ?: current.parent
            if (parentKey != null) {
                val latestSnap = getSnapshotUnlocked(forceRefresh = true)
                val latestCtx = TaskCorpusContext(latestSnap.tasks, now.toLocalDate(), dialect)
                val parentTask = latestCtx.byAnyId[parentKey] ?: latestCtx.byAnyId[parentKey.lowercase()]
                if (parentTask != null && !parentTask.status.isTerminal) {
                    val siblings = latestCtx.childrenOf(parentTask)
                    if (siblings.isNotEmpty() && siblings.all { it.status.isTerminal }) {
                        val loaded = configManager.loadState()
                        val cascade = loaded.parentCascade.toMutableMap()
                        cascade[parentTask.stableId ?: parentTask.id] = parentTask.status.yamlValue
                        configManager.saveParentCascade(cascade)
                        updateTaskUnlocked(parentTask.id, TaskMutation(status = TaskStatus.DONE), now, deferRefresh)
                    }
                }
            }
        }

        return CompleteTaskResult(resultTask, was_dependency_blocked = wasBlocked, archived = archived, deleted = deleted)
    }

    suspend fun archiveTask(taskId: String): TaskItem = mutex.withLock {
        archiveTaskUnlocked(taskId)
    }

    private suspend fun archiveTaskUnlocked(taskId: String): TaskItem {
        val snap = ensureNotQuarantinedUnlocked()
        val dialect = snap.dialect
        val current = resolveTaskInSnapshot(snap, taskId)

        return when (val src = current.source) {
            is TaskSource.YamlFile -> {
                val archiveDir = dialect.archive.yamlNotesArchiveFolder.trim('/')
                val fileName = src.relativePath.substringAfterLast('/')
                val desiredDest = "$archiveDir/$fileName"
                val dest = if (src.relativePath == desiredDest) desiredDest else uniqueRelativePath(desiredDest)
                if (src.relativePath != dest) {
                    storage.move(src.relativePath, dest)
                    invalidateFile(src.relativePath)
                    invalidateFile(dest)
                    refreshUnlocked()
                }
                val refreshed = getSnapshotUnlocked(forceRefresh = true)
                runCatching { resolveTaskInSnapshot(refreshed, current.stableId ?: current.id) }.getOrNull()
                    ?: current.copy(source = TaskSource.YamlFile(dest))
            }
            is TaskSource.InlineLine -> {
                val archiveFile = dialect.archive.inlineArchiveFile
                if (src.relativePath.replace('\\', '/').trim('/') == archiveFile.replace('\\', '/').trim('/')) {
                    return current
                }
                val existing = storage.readText(src.relativePath)
                    ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "File not found: ${src.relativePath}")
                val removed = InlineTaskCodec.deleteLineInFile(existing, src.lineNumber, src.rawLine)

                val archiveContent = storage.readText(archiveFile).orEmpty()
                val sectionHeader = "${dialect.archive.fromSectionPrefix} ${src.relativePath}"
                val appended = if (archiveContent.contains(sectionHeader)) {
                    archiveContent.trimEnd() + "\n${src.rawLine.trimStart()}\n"
                } else {
                    val base = archiveContent.trimEnd()
                    val prefix = if (base.isEmpty()) "" else "$base\n\n"
                    "$prefix$sectionHeader\n${src.rawLine.trimStart()}\n"
                }
                // Write archive first so a failure cannot delete the only copy of the task.
                storage.writeText(archiveFile, appended)
                invalidateFile(archiveFile)

                storage.writeText(src.relativePath, removed)
                invalidateFile(src.relativePath)
                refreshUnlocked()
                current.copy(source = src.copy(relativePath = archiveFile))
            }
        }
    }

    suspend fun deleteTask(
        taskId: String,
        confirmTitle: String? = null,
        requireConfirm: Boolean = false,
        deferRefresh: Boolean = false
    ): Boolean = mutex.withLock {
        deleteTaskUnlocked(taskId, confirmTitle, requireConfirm, deferRefresh)
    }

    private suspend fun deleteTaskUnlocked(
        taskId: String,
        confirmTitle: String? = null,
        requireConfirm: Boolean = false,
        deferRefresh: Boolean = false
    ): Boolean {
        val snap = ensureNotQuarantinedUnlocked()
        val current = resolveTaskInSnapshot(snap, taskId)
        if (requireConfirm) {
            if (confirmTitle.isNullOrBlank() || !confirmTitle.equals(current.title, ignoreCase = true)) {
                throw TaskUtilException(
                    ErrorCode.CONFIRM_TITLE_MISMATCH,
                    "confirm_title '$confirmTitle' does not match task title '${current.title}'"
                )
            }
        }
        return when (val src = current.source) {
            is TaskSource.YamlFile -> {
                val trashPath = uniqueRelativePath(".trash/${src.relativePath.substringAfterLast('/')}")
                val moved = storage.move(src.relativePath, trashPath)
                invalidateFile(src.relativePath)
                if (!deferRefresh) refreshUnlocked()
                moved
            }
            is TaskSource.InlineLine -> {
                val existing = storage.readText(src.relativePath) ?: return false
                val updated = InlineTaskCodec.deleteLineInFile(existing, src.lineNumber, src.rawLine)
                storage.writeText(src.relativePath, updated)
                invalidateFile(src.relativePath)
                if (!deferRefresh) refreshUnlocked()
                true
            }
        }
    }

    suspend fun moveTask(
        taskId: String,
        targetPath: String,
        sectionHeader: String? = null,
        deferRefresh: Boolean = false
    ): TaskItem = mutex.withLock {
        moveTaskUnlocked(taskId, targetPath, sectionHeader, deferRefresh)
    }

    private suspend fun moveTaskUnlocked(
        taskId: String,
        targetPath: String,
        sectionHeader: String? = null,
        deferRefresh: Boolean = false
    ): TaskItem {
        val snap = ensureNotQuarantinedUnlocked()
        val current = resolveTaskInSnapshot(snap, taskId)
        return when (val src = current.source) {
            is TaskSource.YamlFile -> {
                val desiredDest = if (targetPath.endsWith(".md", ignoreCase = true)) targetPath else "${targetPath.trim('/')}/${src.relativePath.substringAfterLast('/')}"
                val normSrc = src.relativePath.replace('\\', '/').trim('/')
                val normDest = desiredDest.replace('\\', '/').trim('/')
                if (normSrc == normDest) {
                    return current
                }
                val dest = uniqueRelativePath(desiredDest)
                storage.move(src.relativePath, dest)
                invalidateFile(src.relativePath)
                invalidateFile(dest)
                if (!deferRefresh) refreshUnlocked()
                val refreshed = getSnapshotUnlocked(forceRefresh = !deferRefresh)
                runCatching { resolveTaskInSnapshot(refreshed, current.stableId ?: current.id) }.getOrNull()
                    ?: current.copy(source = TaskSource.YamlFile(dest))
            }
            is TaskSource.InlineLine -> {
                val normSrc = src.relativePath.replace('\\', '/').trim('/')
                val normDest = targetPath.replace('\\', '/').trim('/')
                val srcContent = storage.readText(src.relativePath)
                    ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Source file missing: ${src.relativePath}")
                val updatedSrc = InlineTaskCodec.deleteLineInFile(srcContent, src.lineNumber, src.rawLine)
                val lineToInsert = src.rawLine.trimStart()

                if (normSrc == normDest) {
                    val updatedSameFile = insertUnderSectionHeading(updatedSrc, lineToInsert, sectionHeader)
                    storage.writeText(targetPath, updatedSameFile)
                    invalidateFile(targetPath)
                } else {
                    val destContent = storage.readText(targetPath).orEmpty()
                    val updatedDest = insertUnderSectionHeading(destContent, lineToInsert, sectionHeader)
                    // Write destination first so a failure leaves the source task intact.
                    storage.writeText(targetPath, updatedDest)
                    invalidateFile(targetPath)

                    storage.writeText(src.relativePath, updatedSrc)
                    invalidateFile(src.relativePath)
                }
                if (!deferRefresh) refreshUnlocked()
                val refreshed = getSnapshotUnlocked(forceRefresh = !deferRefresh)
                runCatching { resolveTaskInSnapshot(refreshed, current.stableId ?: current.id) }.getOrNull()
                    ?: current.copy(source = src.copy(relativePath = targetPath))
            }
        }
    }

    suspend fun convertTask(taskId: String, dryRun: Boolean = false): TaskItem = mutex.withLock {
        convertTaskUnlocked(taskId, dryRun)
    }

    private suspend fun convertTaskUnlocked(taskId: String, dryRun: Boolean = false): TaskItem {
        val snap = ensureNotQuarantinedUnlocked()
        val dialect = snap.dialect
        val current = resolveTaskInSnapshot(snap, taskId)

        return when (val src = current.source) {
            is TaskSource.InlineLine -> {
                val req = NewTaskRequest(
                    title = current.title,
                    status = current.status,
                    priority = current.priority,
                    dueDate = current.dueDate,
                    dueTime = current.dueTime,
                    scheduledDate = current.scheduledDate,
                    scheduledTime = current.scheduledTime,
                    startDate = current.startDate,
                    startTime = current.startTime,
                    projects = current.effectiveProjects,
                    contexts = current.contexts,
                    parent = current.parent,
                    dependsOn = current.dependsOn,
                    onCompletion = current.onCompletion,
                    durationMinutes = current.durationMinutes,
                    tags = current.tags,
                    recurrence = current.recurrence,
                    reminderAt = current.reminderAt,
                    props = current.props,
                    explicitId = current.stableId
                )
                if (dryRun) return current
                val created = createTaskUnlocked(req)
                deleteTaskUnlocked(current.id)
                created
            }
            is TaskSource.YamlFile -> {
                if (current.bodyMarkdown.isNotBlank()) {
                    throw TaskUtilException(
                        ErrorCode.LOSSY_CONVERSION,
                        "Cannot convert YamlNotes file to inline without losing markdown body"
                    )
                }
                val multiLineProps = current.props.entries.filter { (_, v) -> v.toString().contains('\n') }.map { it.key }
                if (multiLineProps.isNotEmpty()) {
                    throw TaskUtilException(
                        ErrorCode.LOSSY_CONVERSION,
                        "Cannot convert YamlNotes file to inline without losing multi-line fields: ${multiLineProps.joinToString(", ")}"
                    )
                }
                if (dryRun) return current
                val targetFile = dialect.newTaskDefaults.inlineFile
                val created = createTaskUnlocked(
                    NewTaskRequest(
                        title = current.title,
                        status = current.status,
                        priority = current.priority,
                        dueDate = current.dueDate,
                        dueTime = current.dueTime,
                        scheduledDate = current.scheduledDate,
                        scheduledTime = current.scheduledTime,
                        startDate = current.startDate,
                        startTime = current.startTime,
                        projects = current.effectiveProjects,
                        contexts = current.contexts,
                        parent = current.parent,
                        dependsOn = current.dependsOn,
                        onCompletion = current.onCompletion,
                        durationMinutes = current.durationMinutes,
                        tags = current.tags,
                        recurrence = current.recurrence,
                        reminderAt = current.reminderAt,
                        props = current.props,
                        explicitId = current.stableId,
                        inlineFileRelativePath = targetFile
                    )
                )
                val trashPath = uniqueRelativePath(".trash/${src.relativePath.substringAfterLast('/')}")
                storage.move(src.relativePath, trashPath)
                invalidateFile(src.relativePath)
                refreshUnlocked()
                created
            }
        }
    }

    suspend fun outdentTask(taskId: String): TaskItem = mutex.withLock {
        val snap = ensureNotQuarantinedUnlocked()
        val current = resolveTaskInSnapshot(snap, taskId)
        val parentKey = current.parentId ?: current.parent ?: return@withLock current
        val ctx = TaskCorpusContext(snap.tasks, LocalDate.now(), snap.dialect)
        val parentTask = ctx.byAnyId[parentKey] ?: ctx.byAnyId[parentKey.lowercase()]
        val grandparent = parentTask?.parent
        updateTaskUnlocked(
            current.id,
            TaskMutation(
                parent = grandparent,
                clearParent = grandparent == null
            )
        )
    }

    suspend fun bulkExecute(
        ids: List<String>?,
        query: String?,
        acknowledgeCount: Int? = null,
        acknowledgeIds: List<String>? = null,
        dryRun: Boolean = false,
        requireAcknowledgeTrue: Boolean = false,
        acknowledgeFlag: Boolean = false,
        deferRefresh: Boolean = false,
        action: suspend (TaskItem) -> BulkOutcomeItem
    ): BulkOperationResult {
        val snap = getSnapshot(forceRefresh = true)
        val targets = resolveBulkTargets(snap, ids, query)
        val matchedIds = targets.map { it.stableId ?: it.id }

        if (dryRun) {
            if (deferRefresh) {
            refresh()
        }
        return BulkOperationResult(
                dry_run = true,
                matched_count = targets.size,
                matched_ids = matchedIds
            )
        }

        if (requireAcknowledgeTrue && !acknowledgeFlag) {
            throw TaskUtilException(ErrorCode.ACKNOWLEDGE_REQUIRED, "bulk_delete_tasks requires acknowledge=true")
        }

        if (ids == null && !query.isNullOrBlank()) {
            when {
                acknowledgeIds != null -> {
                    val expectedSet = acknowledgeIds.toSet()
                    val actualSet = targets.flatMap { listOfNotNull(it.id, it.stableId) }.toSet()
                    val allMatched = targets.all { (it.stableId ?: it.id) in expectedSet || it.id in expectedSet }
                    if (!allMatched || acknowledgeIds.size != targets.size) {
                        throw TaskUtilException(
                            ErrorCode.ACKNOWLEDGE_REQUIRED,
                            "acknowledge_ids mismatch: expected ${acknowledgeIds.size}, matched ${targets.size}",
                            hint = "Run with dry_run=true and pass exact matched_ids"
                        )
                    }
                }
                acknowledgeCount != null -> {
                    if (acknowledgeCount != targets.size) {
                        throw TaskUtilException(
                            ErrorCode.ACKNOWLEDGE_REQUIRED,
                            "acknowledge_count ($acknowledgeCount) != matched_count (${targets.size})"
                        )
                    }
                }
                else -> {
                    throw TaskUtilException(
                        ErrorCode.ACKNOWLEDGE_REQUIRED,
                        "Query-targeted bulk mutation requires acknowledge_ids or acknowledge_count",
                        hint = "Run with dry_run=true first"
                    )
                }
            }
        }

        val outcomes = mutableListOf<BulkOutcomeItem>()
        for (t in targets) {
            val outcome = try {
                action(t)
            } catch (e: Exception) {
                BulkOutcomeItem(id = t.stableId ?: t.id, ok = false, error = e.message)
            }
            outcomes.add(outcome)
        }
        if (deferRefresh) {
            refresh()
        }
        return BulkOperationResult(
            dry_run = false,
            matched_count = targets.size,
            matched_ids = matchedIds,
            applied_count = outcomes.count { it.ok },
            outcomes = outcomes
        )
    }

    private fun resolveBulkTargets(snap: VaultSnapshot, ids: List<String>?, query: String?): List<TaskItem> {
        if (ids != null && !query.isNullOrBlank()) {
            throw TaskUtilException(ErrorCode.USAGE_ERROR, "Pass either 'ids' or 'query', not both")
        }
        if (ids == null && query.isNullOrBlank()) {
            throw TaskUtilException(ErrorCode.USAGE_ERROR, "Pass either 'ids' or 'query'")
        }
        if (ids != null) {
            return ids.map { ref -> resolveTaskInSnapshot(snap, ref) }
        }
        return QueryEvaluator.filter(snap.tasks, query!!, LocalDate.now(), snap.dialect)
    }

    suspend fun doctor(): DoctorReport {
        val snap = getSnapshot(forceRefresh = true)
        val q = snap.health as? SettingsHealth.Quarantined
        val ctx = TaskCorpusContext(snap.tasks, LocalDate.now(), snap.dialect)

        val danglingParents = snap.tasks.mapNotNull { t ->
            val p = t.parent
            if (p != null && ctx.parentOf(t) == null) "${t.id} -> $p" else null
        }
        val danglingDeps = snap.tasks.flatMap { t ->
            t.dependsOn.mapNotNull { dep ->
                if (ctx.byAnyId[dep] == null) "${t.id} -> $dep" else null
            }
        }
        val warnings = mutableListOf<String>()
        if (q != null) warnings.add("Quarantined: ${q.filePath} (${q.reason})")
        if (danglingParents.isNotEmpty()) warnings.add("${danglingParents.size} dangling parent references")
        if (danglingDeps.isNotEmpty()) warnings.add("${danglingDeps.size} dangling dependency references")

        return DoctorReport(
            healthy = q == null,
            quarantined = q != null,
            quarantine_file = q?.filePath,
            quarantine_reason = q?.reason,
            settings_present = snap.dialect.settingsPresentOnDisk,
            dialect_preset = snap.dialect.presetName,
            spaces_count = snap.spaces.size,
            tasks_count = snap.tasks.size,
            projects_count = snap.projects.size,
            dangling_parents = danglingParents,
            dangling_dependencies = danglingDeps,
            warnings = warnings
        )
    }

    suspend fun lintTask(lines: List<String>): List<LintIssue> {
        val dialect = getSnapshot().dialect
        return lines.map { line ->
            val parsed = InlineTaskCodec.parseLine("lint.md", 1, line, dialect)
            if (parsed == null) {
                LintIssue(line = line, valid = false, errors = listOf("Line is not a valid markdown task checkbox item"))
            } else {
                val errs = mutableListOf<String>()
                if (parsed.title.isBlank()) errs.add("Task title is empty")
                LintIssue(line = line, valid = errs.isEmpty(), errors = errs, parsed_title = parsed.title)
            }
        }
    }

    suspend fun normalizeReferences(dryRun: Boolean = false): Map<String, Int> {
        val snap = ensureNotQuarantined()
        val ctx = TaskCorpusContext(snap.tasks, LocalDate.now(), snap.dialect)
        var rewritten = 0
        for (t in snap.tasks) {
            val newDeps = t.dependsOn.map { ref ->
                val target = ctx.byAnyId[ref]
                target?.stableId ?: ref
            }
            if (newDeps != t.dependsOn) {
                rewritten++
                if (!dryRun) {
                    updateTask(t.id, TaskMutation(dependsOn = newDeps))
                }
            }
        }
        return mapOf("rewritten_tasks" to rewritten)
    }

    // Space & Property CRUD wrappers
    suspend fun listSpaces(includeCounts: Boolean = false): List<Pair<SpaceDefinition, Int?>> {
        val snap = getSnapshot(forceRefresh = true)
        return snap.spaces.map { sp ->
            val count = if (includeCounts) SpaceEvaluator.evaluate(sp, snap.tasks).size else null
            sp to count
        }
    }

    suspend fun getSpace(idOrSlug: String?): List<SpaceDefinition> {
        val snap = getSnapshot(forceRefresh = true)
        if (idOrSlug.isNullOrBlank()) return snap.spaces
        val found = snap.spaces.firstOrNull {
            it.id.equals(idOrSlug, true) || it.slug.equals(idOrSlug, true)
        } ?: throw TaskUtilException(ErrorCode.NOT_FOUND, "Space not found: $idOrSlug")
        return listOf(found)
    }

    suspend fun setSpace(space: SpaceDefinition): SpaceDefinition = mutex.withLock {
        ensureNotQuarantinedUnlocked()
        val saved = configManager.saveSpace(space)
        refreshUnlocked()
        saved
    }

    suspend fun deleteSpace(idOrSlug: String): Boolean = mutex.withLock {
        ensureNotQuarantinedUnlocked()
        val ok = configManager.deleteSpace(idOrSlug)
        if (!ok) throw TaskUtilException(ErrorCode.NOT_FOUND, "Space not found: $idOrSlug")
        refreshUnlocked()
        true
    }

    suspend fun validateSpace(space: SpaceDefinition): List<SpaceValidationIssue> = SpaceValidator.validate(space)

    suspend fun listProperties(): List<CustomPropertyDef> = getSnapshot(forceRefresh = true).properties

    suspend fun setProperty(prop: CustomPropertyDef): List<CustomPropertyDef> = mutex.withLock {
        ensureNotQuarantinedUnlocked()
        val current = configManager.loadState().properties.toMutableList()
        val idx = current.indexOfFirst { it.key == prop.key }
        if (idx >= 0) current[idx] = prop else current.add(prop)
        configManager.saveProperties(current)
        refreshUnlocked()
        current
    }

    suspend fun moveProperty(key: String, beforeKey: String? = null, afterKey: String? = null): List<CustomPropertyDef> = mutex.withLock {
        ensureNotQuarantinedUnlocked()
        val current = configManager.loadState().properties.toMutableList()
        val idx = current.indexOfFirst { it.key == key }
        if (idx < 0) throw TaskUtilException(ErrorCode.NOT_FOUND, "Property not found: $key")
        val item = current.removeAt(idx)
        val insertIdx = when {
            beforeKey != null -> current.indexOfFirst { it.key == beforeKey }.takeIf { it >= 0 } ?: current.size
            afterKey != null -> current.indexOfFirst { it.key == afterKey }.takeIf { it >= 0 }?.plus(1) ?: current.size
            else -> current.size
        }
        current.add(insertIdx.coerceIn(0, current.size), item)
        val reindexed = current.mapIndexed { i, p -> p.copy(order = i) }
        configManager.saveProperties(reindexed)
        refreshUnlocked()
        reindexed
    }

    suspend fun deleteProperty(key: String): List<CustomPropertyDef> = mutex.withLock {
        ensureNotQuarantinedUnlocked()
        val current = configManager.loadState().properties.filterNot { it.key == key }
        configManager.saveProperties(current)
        refreshUnlocked()
        current
    }

    private fun parseEntry(
        entry: VaultFileEntry,
        dialect: VaultDialect,
        content: String,
        contentDigest: String
    ): CachedFileParse {
        val normalized = entry.relativePath.replace('\\', '/')
        val projDir = dialect.yamlNotes.projectsFolder?.trim('/') ?: TASKUTIL_PROJECTS_DIR

        val extractedMeetingLinks = if (content.contains("event:") && content.contains("event_date:")) {
            val links = mutableMapOf<String, Triple<String, String, String>>()
            val doc = FrontmatterDocument.parse(content)
            val ev = doc.getScalar("event")
            val ser = doc.getScalar("event_series") ?: ev
            val dt = doc.getScalar("event_date")
            if (ev != null && ser != null && dt != null) {
                Regex("-\\s+\\[\\[([^\\]|]+)(?:\\|[^\\]]*)?\\]\\]").findAll(doc.body).forEach { m ->
                    links[m.groupValues[1].trim().lowercase()] = Triple(ev, ser, dt)
                }
            }
            links
        } else emptyMap()

        if (normalized.startsWith("$projDir/") || normalized.startsWith("$TASKUTIL_PROJECTS_DIR/") || normalized.startsWith("$LEGACY_PROJECTS_DIR/") || normalized.startsWith("BeautyTasks/Projects/")) {
            val project = YamlTaskCodec.parseProject(normalized, content)
            return CachedFileParse(entry.lastModifiedMillis, entry.sizeBytes, contentDigest, dialect.presetName, emptyList(), project, extractedMeetingLinks)
        }

        if ((normalized.startsWith("$LEGACY_ROOT/") || normalized.startsWith("BeautyTasks/")) && !normalized.startsWith("$LEGACY_ITEMS_DIR/") && !normalized.startsWith("BeautyTasks/Items/")) {
            return CachedFileParse(entry.lastModifiedMillis, entry.sizeBytes, contentDigest, dialect.presetName, emptyList(), null, extractedMeetingLinks)
        }

        val yamlTask = YamlTaskCodec.parseTask(normalized, content, dialect)
        if (yamlTask != null) {
            val bodyTasks = if (dialect.yamlNotes.parseBodyInlineTasks) {
                InlineTaskCodec.parseFile(normalized, content, dialect)
            } else emptyList()
            return CachedFileParse(
                lastModifiedMillis = entry.lastModifiedMillis,
                sizeBytes = entry.sizeBytes,
                contentDigest = contentDigest,
                presetName = dialect.presetName,
                tasks = listOf(yamlTask) + bodyTasks,
                project = null,
                meetingLinks = extractedMeetingLinks
            )
        }

        val inlineTasks = if (dialect.inline.enabled) {
            InlineTaskCodec.parseFile(normalized, content, dialect)
        } else emptyList()

        return CachedFileParse(
            lastModifiedMillis = entry.lastModifiedMillis,
            sizeBytes = entry.sizeBytes,
            contentDigest = contentDigest,
            presetName = dialect.presetName,
            tasks = inlineTasks,
            project = null,
            meetingLinks = extractedMeetingLinks
        )
    }

    private fun isMetadataAmbiguous(entry: VaultFileEntry, nowMillis: Long): Boolean {
        return entry.lastModifiedMillis <= 0L ||
            entry.sizeBytes <= 0L ||
            entry.lastModifiedMillis % 1000L == 0L ||
            kotlin.math.abs(nowMillis - entry.lastModifiedMillis) <= 2_000L
    }

    private fun sha256Hex(content: String): String {
        val bytes = java.security.MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun validateWriteTarget(relativePath: String, dialect: VaultDialect) {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        val hasHiddenSegment = segments.any { it.startsWith(".") }
        val inSettings = normalized == "taskutil/Settings" ||
            normalized.startsWith("taskutil/Settings/") ||
            normalized == "TaskUtil/Settings" ||
            normalized.startsWith("TaskUtil/Settings/")
        val isConflict = VaultStorageAdapter.isSyncConflictFilename(normalized)
        val isExcluded = VaultStorageAdapter.isIgnoredForTaskScan(
            normalized,
            dialect.excludedFolders,
            dialect.excludedFilenamePatterns
        )
        if (hasHiddenSegment || inSettings || isConflict || isExcluded) {
            throw TaskUtilException(
                ErrorCode.INVALID_VALUE,
                "New tasks cannot be saved to '$relativePath' because it is excluded from scanning or is a sync-conflict file."
            )
        }
    }

    private suspend fun uniqueRelativePath(targetPath: String): String {
        val normalized = targetPath.replace('\\', '/').trimStart('/')
        if (storage.readText(normalized) == null) return normalized
        val dotIdx = normalized.lastIndexOf('.')
        val slashIdx = normalized.lastIndexOf('/')
        val (stem, ext) = if (dotIdx > slashIdx) {
            normalized.substring(0, dotIdx) to normalized.substring(dotIdx)
        } else {
            normalized to ""
        }
        var counter = 2
        while (true) {
            val candidate = "$stem ($counter)$ext"
            if (storage.readText(candidate) == null) return candidate
            counter++
        }
    }

    private fun insertUnderSectionHeading(destContent: String, lineToInsert: String, sectionHeader: String?): String {
        if (sectionHeader.isNullOrBlank()) {
            val base = destContent.trimEnd()
            return if (base.isEmpty()) "$lineToInsert\n" else "$base\n$lineToInsert\n"
        }
        val targetHeading = sectionHeader.trim()
        val newline = if (destContent.contains("\r\n")) "\r\n" else "\n"
        val lines = destContent.replace("\r\n", "\n").split('\n').toMutableList()
        val idx = lines.indexOfFirst { it.trim() == targetHeading }
        if (idx >= 0) {
            lines.add(idx + 1, lineToInsert)
            return lines.joinToString(newline)
        }
        val base = destContent.trimEnd()
        return if (base.isEmpty()) "$sectionHeader\n$lineToInsert\n" else "$base\n\n$sectionHeader\n$lineToInsert\n"
    }

    private fun invalidateFile(relativePath: String) {
        fileCache.remove(relativePath.replace('\\', '/'))
    }

    companion object {
        const val TASKUTIL_PROJECTS_DIR = "taskutil/Projects"
        const val LEGACY_ROOT = "Legacy"
        const val LEGACY_ITEMS_DIR = "Legacy/Items"
        const val LEGACY_PROJECTS_DIR = "Legacy/Projects"
    }
}
