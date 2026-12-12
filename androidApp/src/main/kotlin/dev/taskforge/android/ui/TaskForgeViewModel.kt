package dev.taskforge.android.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.taskforge.android.calendar.DeviceGoogleCalendar
import dev.taskforge.android.calendar.GoogleCalendarSyncManager
import dev.taskforge.android.notifications.ReminderScheduler
import dev.taskforge.android.storage.AndroidVaultStorageFactory
import dev.taskforge.android.storage.AppPreferencesState
import dev.taskforge.android.storage.VaultPreferences
import dev.taskforge.android.widget.TaskForgeWidgetProvider
import dev.taskforge.core.config.CustomPropertyDef
import dev.taskforge.core.config.DefaultSpaces
import dev.taskforge.core.config.SettingsHealth
import dev.taskforge.core.config.SpaceDefinition
import dev.taskforge.core.config.SpaceEvaluator
import dev.taskforge.core.config.TaskSectionGroup
import dev.taskforge.core.config.VaultDialect
import dev.taskforge.core.model.KanbanColumn
import dev.taskforge.core.model.KanbanGroupBy
import dev.taskforge.core.model.NewTaskRequest
import dev.taskforge.core.model.ProjectItem
import dev.taskforge.core.model.SmartView
import dev.taskforge.core.model.TaskFilter
import dev.taskforge.core.model.TaskForgeException
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.model.TaskMutation
import dev.taskforge.core.model.TaskStatus
import dev.taskforge.core.parser.QuickCaptureParser
import dev.taskforge.core.query.QueryEvaluator
import dev.taskforge.core.service.MetadataBucket
import dev.taskforge.core.service.TaskQueryEngine
import dev.taskforge.core.service.VaultSnapshot
import dev.taskforge.core.service.VaultTaskService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    TASKS("Tasks"),
    PROJECTS("Projects"),
    KANBAN("Kanban"),
    SETTINGS("Settings")
}

data class TaskForgeUiState(
    val activeTab: AppTab = AppTab.TASKS,
    val preferences: AppPreferencesState = AppPreferencesState(),
    val isLoading: Boolean = false,
    val allTasks: List<TaskItem> = emptyList(),
    val filteredTasks: List<TaskItem> = emptyList(),
    val taskSections: List<TaskSectionGroup> = emptyList(),
    val projects: List<ProjectItem> = emptyList(),
    val projectSummaries: List<MetadataBucket> = emptyList(),
    val tagSummaries: List<MetadataBucket> = emptyList(),
    val contextSummaries: List<MetadataBucket> = emptyList(),
    val spaces: List<SpaceDefinition> = DefaultSpaces.all(),
    val properties: List<CustomPropertyDef> = emptyList(),
    val selectedSpaceId: String = "today",
    val activeQuickFilterIds: Set<String> = emptySet(),
    val listGroupByOverride: String? = null,
    val dialect: VaultDialect = VaultDialect.taskForgeDefaultPreset(),
    val isQuarantined: Boolean = false,
    val quarantineMessage: String? = null,
    val queryParseError: String? = null,
    val scannedFiles: Int = 0,
    val selectedProject: String? = null,
    val selectedTag: String? = null,
    val selectedContext: String? = null,
    val searchQuery: String = "",
    val includeCompleted: Boolean = false,
    val selectedTaskIds: Set<String> = emptySet(),
    val kanbanGroupBy: KanbanGroupBy = KanbanGroupBy.STATUS,
    val kanbanColumns: List<KanbanColumn> = emptyList(),
    val availableCalendars: List<DeviceGoogleCalendar> = emptyList(),
    val lastCalendarSyncSummary: String? = null,
    val editingTask: TaskItem? = null,
    val showQuickCapture: Boolean = false,
    val quickCaptureInitialText: String = "",
    val editingSpace: SpaceDefinition? = null,
    val showNewSpaceSheet: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val hasVaultConnected: Boolean
        get() = AndroidVaultStorageFactory.hasVaultConfigured(preferences)
    val overdueCount: Int
        get() = TaskQueryEngine.filterAndSort(allTasks, TaskFilter(smartView = SmartView.OVERDUE)).size
    val allTags: List<String>
        get() = allTasks.flatMap { it.tags }.distinct().sorted()
    val allContexts: List<String>
        get() = allTasks.flatMap { it.contexts }.distinct().sorted()
    val activeSpace: SpaceDefinition?
        get() = spaces.firstOrNull { it.slug == selectedSpaceId || it.id == selectedSpaceId }
}

class TaskForgeViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = VaultPreferences(application)
    private var currentService: VaultTaskService? = null
    private var currentStorageSignature: String? = null
    private var pendingDeepLinkTaskRef: String? = null

    private val _uiState = MutableStateFlow(TaskForgeUiState())
    val uiState: StateFlow<TaskForgeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.stateFlow.collect { prefState ->
                _uiState.update { it.copy(preferences = prefState) }
                val sig = "${prefState.vaultTreeUri}|${prefState.vaultDirectPath}|${prefState.preferDirectFileAccess}|${AndroidVaultStorageFactory.hasAllFilesAccess()}"
                if (AndroidVaultStorageFactory.hasVaultConfigured(prefState) && sig != currentStorageSignature) {
                    connectAndRefresh(prefState)
                }
                if (GoogleCalendarSyncManager.hasCalendarPermissions(getApplication())) {
                    refreshAvailableCalendars()
                }
            }
        }
    }

    fun onVaultSelected(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.takePersistableUriPermission(uri, flags) }

        val resolvedDirect = AndroidVaultStorageFactory.tryResolveDirectPathFromTreeUri(uri)
        viewModelScope.launch {
            prefs.setVaultTreeUri(uri, resolvedDirect)
            val snapPrefs = prefs.getSnapshot()
            connectAndRefresh(snapPrefs)
            ReminderScheduler.ensurePeriodicSync(getApplication())
        }
    }

    fun setDirectVaultPath(path: String?) {
        viewModelScope.launch {
            prefs.setDirectVaultPath(path)
        }
    }

    fun setPreferDirectAccess(prefer: Boolean) {
        viewModelScope.launch {
            prefs.setPreferDirectFileAccess(prefer)
        }
    }

    fun refreshVault() {
        val snapPrefs = _uiState.value.preferences
        if (!AndroidVaultStorageFactory.hasVaultConfigured(snapPrefs)) return
        viewModelScope.launch {
            connectAndRefresh(snapPrefs)
        }
    }

    fun initializeVaultSettings() {
        val service = currentService ?: return
        viewModelScope.launch {
            runCatching {
                val snap = service.initializeVaultSettings()
                applySnapshotToState(snap)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to initialize settings") }
            }
        }
    }

    private suspend fun connectAndRefresh(prefState: AppPreferencesState) {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        runCatching {
            val sig = "${prefState.vaultTreeUri}|${prefState.vaultDirectPath}|${prefState.preferDirectFileAccess}|${AndroidVaultStorageFactory.hasAllFilesAccess()}"
            if (currentStorageSignature != sig || currentService == null) {
                val adapter = AndroidVaultStorageFactory.create(getApplication(), prefState)
                    ?: error("Vault folder could not be opened")
                currentStorageSignature = sig
                currentService = VaultTaskService(adapter)
            }
            val service = currentService!!
            var snapshot = service.refresh()

            if (prefState.googleCalendarSyncEnabled &&
                prefState.selectedGoogleCalendarId != null &&
                GoogleCalendarSyncManager.hasCalendarPermissions(getApplication())
            ) {
                val report = GoogleCalendarSyncManager.syncWithVault(
                    context = getApplication(),
                    tasks = snapshot.tasks,
                    calendarId = prefState.selectedGoogleCalendarId,
                    removeCompleted = prefState.removeCompletedFromCalendar,
                    service = service
                )
                if (report.pulledToVault > 0) {
                    snapshot = service.refresh()
                }
                _uiState.update { it.copy(lastCalendarSyncSummary = report.summary()) }
            }

            ReminderScheduler.scheduleAll(getApplication(), snapshot.tasks, prefState.notificationsEnabled)
            TaskForgeWidgetProvider.refreshAllWidgets(getApplication())
            applySnapshotToState(snapshot)

            pendingDeepLinkTaskRef?.let { ref ->
                pendingDeepLinkTaskRef = null
                val found = snapshot.tasks.firstOrNull {
                    it.stableId == ref || it.id == ref || it.id.startsWith(ref) || (it.stableId?.startsWith(ref) == true)
                }
                if (found != null) {
                    _uiState.update { it.copy(editingTask = found) }
                }
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Failed to read vault") }
        }
    }

    private fun applySnapshotToState(snapshot: VaultSnapshot) {
        val q = snapshot.health as? SettingsHealth.Quarantined
        _uiState.update { state ->
            recomputeDerived(
                state.copy(
                    isLoading = false,
                    allTasks = snapshot.tasks,
                    projects = snapshot.projects,
                    spaces = snapshot.spaces,
                    properties = snapshot.properties,
                    dialect = snapshot.dialect,
                    isQuarantined = q != null,
                    quarantineMessage = q?.reason,
                    scannedFiles = snapshot.scannedFiles
                )
            )
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectSpace(spaceId: String) {
        _uiState.update {
            recomputeDerived(
                it.copy(
                    selectedSpaceId = spaceId,
                    activeQuickFilterIds = emptySet(),
                    selectedTaskIds = emptySet()
                )
            )
        }
    }

    fun openSpaceInTasks(spaceId: String) {
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.TASKS,
                    selectedSpaceId = spaceId,
                    activeQuickFilterIds = emptySet(),
                    selectedProject = null,
                    selectedTag = null,
                    selectedContext = null,
                    selectedTaskIds = emptySet()
                )
            )
        }
    }

    fun toggleQuickFilter(quickFilterId: String) {
        _uiState.update { state ->
            val next = state.activeQuickFilterIds.toMutableSet()
            if (!next.add(quickFilterId)) next.remove(quickFilterId)
            recomputeDerived(state.copy(activeQuickFilterIds = next))
        }
    }

    fun setListGroupByOverride(groupBy: String?) {
        _uiState.update { recomputeDerived(it.copy(listGroupByOverride = groupBy)) }
    }

    fun setProjectFilter(project: String?) {
        _uiState.update { recomputeDerived(it.copy(selectedProject = project)) }
    }

    fun setTagFilter(tag: String?) {
        _uiState.update { recomputeDerived(it.copy(selectedTag = tag)) }
    }

    fun setContextFilter(ctx: String?) {
        _uiState.update { recomputeDerived(it.copy(selectedContext = ctx)) }
    }

    fun openProjectTasks(projectName: String) {
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.TASKS,
                    selectedSpaceId = "__all__",
                    selectedProject = projectName,
                    selectedTag = null,
                    selectedContext = null,
                    includeCompleted = false
                )
            )
        }
    }

    fun openProjectKanban(projectName: String) {
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.KANBAN,
                    kanbanGroupBy = KanbanGroupBy.STATUS,
                    selectedProject = projectName
                )
            )
        }
    }

    fun openTagTasks(tag: String) {
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.TASKS,
                    selectedSpaceId = "__all__",
                    selectedTag = tag,
                    selectedProject = null,
                    selectedContext = null,
                    includeCompleted = false
                )
            )
        }
    }

    fun openContextTasks(ctx: String) {
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.TASKS,
                    selectedSpaceId = "__all__",
                    selectedContext = ctx,
                    selectedProject = null,
                    selectedTag = null,
                    includeCompleted = false
                )
            )
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { recomputeDerived(it.copy(searchQuery = query)) }
    }

    fun setIncludeCompleted(include: Boolean) {
        _uiState.update { recomputeDerived(it.copy(includeCompleted = include)) }
    }

    fun setKanbanGroupBy(groupBy: KanbanGroupBy) {
        _uiState.update { recomputeDerived(it.copy(kanbanGroupBy = groupBy)) }
    }

    fun openQuickCapture(show: Boolean, initialText: String = "") {
        _uiState.update {
            it.copy(
                showQuickCapture = show,
                quickCaptureInitialText = if (show) initialText else ""
            )
        }
    }

    fun openTaskEditor(task: TaskItem?) {
        _uiState.update { it.copy(editingTask = task) }
    }

    fun openSpaceEditor(space: SpaceDefinition?) {
        _uiState.update { it.copy(editingSpace = space, showNewSpaceSheet = false) }
    }

    fun openNewSpaceCreator() {
        _uiState.update { it.copy(editingSpace = null, showNewSpaceSheet = true) }
    }

    fun closeSpaceEditor() {
        _uiState.update { it.copy(editingSpace = null, showNewSpaceSheet = false) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun dismissInfo() {
        _uiState.update { it.copy(infoMessage = null) }
    }

    fun showInfo(msg: String) {
        _uiState.update { it.copy(infoMessage = msg) }
    }

    // Multi-select bulk operations
    fun toggleTaskSelection(taskId: String) {
        _uiState.update { state ->
            val next = state.selectedTaskIds.toMutableSet()
            if (!next.add(taskId)) next.remove(taskId)
            state.copy(selectedTaskIds = next)
        }
    }

    fun selectAllFiltered() {
        _uiState.update { state ->
            state.copy(selectedTaskIds = state.filteredTasks.map { it.id }.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedTaskIds = emptySet()) }
    }

    fun bulkCompleteSelected() {
        val service = currentService ?: return
        val ids = _uiState.value.selectedTaskIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                for (id in ids) {
                    runCatching { service.completeTask(id) }
                }
                val snap = service.refresh()
                afterVaultMutation(snap)
                _uiState.update { it.copy(selectedTaskIds = emptySet()) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Bulk complete failed") }
            }
        }
    }

    fun bulkUpdateSelected(mutation: TaskMutation) {
        val service = currentService ?: return
        val ids = _uiState.value.selectedTaskIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                for (id in ids) {
                    runCatching { service.updateTask(id, mutation) }
                }
                val snap = service.refresh()
                afterVaultMutation(snap)
                _uiState.update { it.copy(selectedTaskIds = emptySet()) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Bulk update failed") }
            }
        }
    }

    fun bulkDeleteSelected() {
        val service = currentService ?: return
        val ids = _uiState.value.selectedTaskIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                for (id in ids) {
                    runCatching { service.deleteTask(id) }
                }
                val snap = service.refresh()
                afterVaultMutation(snap)
                _uiState.update { it.copy(selectedTaskIds = emptySet()) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Bulk delete failed") }
            }
        }
    }

    fun saveSpace(space: SpaceDefinition) {
        val service = currentService ?: return
        viewModelScope.launch {
            runCatching {
                service.setSpace(space)
                val snap = service.refresh()
                applySnapshotToState(snap)
                TaskForgeWidgetProvider.refreshAllWidgets(getApplication())
                _uiState.update { it.copy(editingSpace = null, showNewSpaceSheet = false, selectedSpaceId = space.slug) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to save view") }
            }
        }
    }

    fun deleteSpace(slugOrId: String) {
        val service = currentService ?: return
        viewModelScope.launch {
            runCatching {
                service.deleteSpace(slugOrId)
                val snap = service.refresh()
                applySnapshotToState(snap)
                TaskForgeWidgetProvider.refreshAllWidgets(getApplication())
                if (_uiState.value.selectedSpaceId == slugOrId) {
                    selectSpace("today")
                }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to delete view") }
            }
        }
    }

    fun createTask(request: NewTaskRequest) {
        val service = currentService ?: return
        viewModelScope.launch {
            runCatching {
                val activeSpace = _uiState.value.activeSpace
                service.createTask(request.copy(spaceId = activeSpace?.slug))
                val snapshot = service.refresh()
                afterVaultMutation(snapshot)
                _uiState.update { it.copy(showQuickCapture = false, quickCaptureInitialText = "") }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to create task") }
            }
        }
    }

    fun addSubtask(parentTask: TaskItem, childTitle: String) {
        val service = currentService ?: return
        val clean = childTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val req = NewTaskRequest(
                    title = clean,
                    parent = parentTask.stableId ?: parentTask.title,
                    projects = parentTask.effectiveProjects,
                    inlineFileRelativePath = if (parentTask.isInline) parentTask.source.relativePath else null
                )
                service.createTask(req)
                val snapshot = service.refresh()
                afterVaultMutation(snapshot)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to create subtask") }
            }
        }
    }

    fun updateTask(taskId: String, mutation: TaskMutation) {
        val service = currentService ?: return
        viewModelScope.launch {
            runCatching {
                service.updateTask(taskId, mutation)
                val snapshot = service.refresh()
                afterVaultMutation(snapshot)
                _uiState.update { it.copy(editingTask = null) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to update task") }
            }
        }
    }

    fun convertTaskFormat(taskId: String) {
        val service = currentService ?: return
        viewModelScope.launch {
            runCatching {
                val converted = service.convertTask(taskId)
                val snapshot = service.refresh()
                afterVaultMutation(snapshot)
                _uiState.update {
                    it.copy(
                        editingTask = converted,
                        infoMessage = "Converted to ${if (converted.isYaml) "TaskNotes file" else "Dataview inline task"}"
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to convert task") }
            }
        }
    }

    fun archiveTask(taskId: String) {
        val service = currentService ?: return
        viewModelScope.launch {
            runCatching {
                service.archiveTask(taskId)
                val snapshot = service.refresh()
                afterVaultMutation(snapshot)
                _uiState.update { it.copy(editingTask = null) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to archive task") }
            }
        }
    }

    fun toggleComplete(task: TaskItem) {
        val service = currentService ?: return
        viewModelScope.launch {
            runCatching {
                if (task.status.isTerminal) {
                    service.updateTask(task.id, TaskMutation(status = TaskStatus.TODO))
                } else {
                    service.completeTask(task.id)
                }
                val snapshot = service.refresh()
                afterVaultMutation(snapshot)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to update status") }
            }
        }
    }

    fun deleteTask(taskId: String) {
        val service = currentService ?: return
        viewModelScope.launch {
            runCatching {
                service.deleteTask(taskId)
                val snapshot = service.refresh()
                afterVaultMutation(snapshot)
                _uiState.update { it.copy(editingTask = null) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to delete task") }
            }
        }
    }

    private suspend fun afterVaultMutation(snapshot: VaultSnapshot) {
        val prefState = _uiState.value.preferences
        val service = currentService
        var finalSnapshot = snapshot
        if (service != null &&
            prefState.googleCalendarSyncEnabled &&
            prefState.selectedGoogleCalendarId != null &&
            GoogleCalendarSyncManager.hasCalendarPermissions(getApplication())
        ) {
            val report = GoogleCalendarSyncManager.syncWithVault(
                context = getApplication(),
                tasks = snapshot.tasks,
                calendarId = prefState.selectedGoogleCalendarId,
                removeCompleted = prefState.removeCompletedFromCalendar,
                service = service
            )
            if (report.pulledToVault > 0) {
                finalSnapshot = service.refresh()
            }
            _uiState.update { it.copy(lastCalendarSyncSummary = report.summary()) }
        }
        ReminderScheduler.scheduleAll(getApplication(), finalSnapshot.tasks, prefState.notificationsEnabled)
        TaskForgeWidgetProvider.refreshAllWidgets(getApplication())
        applySnapshotToState(finalSnapshot)
    }

    fun updateDefaultCapture(inline: Boolean, inlineFile: String) {
        viewModelScope.launch {
            prefs.setDefaultCaptureMode(inline, inlineFile)
        }
    }

    fun updateNotifications(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setNotificationsEnabled(enabled)
            if (enabled) {
                ReminderScheduler.scheduleAll(getApplication(), _uiState.value.allTasks, true)
            }
        }
    }

    fun updateDailyBriefing(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setDailyBriefing(enabled)
        }
    }

    fun refreshAvailableCalendars() {
        viewModelScope.launch {
            val cals = GoogleCalendarSyncManager.listWritableCalendars(getApplication())
            _uiState.update { it.copy(availableCalendars = cals) }
        }
    }

    fun configureGoogleCalendarSync(
        enabled: Boolean,
        calendarId: Long?,
        calendarName: String?,
        removeCompleted: Boolean
    ) {
        viewModelScope.launch {
            prefs.setGoogleCalendarSync(enabled, calendarId, calendarName, removeCompleted)
            if (enabled) {
                refreshAvailableCalendars()
                syncGoogleCalendarNow()
            }
        }
    }

    fun syncGoogleCalendarNow() {
        val service = currentService ?: return
        val prefState = _uiState.value.preferences
        val calId = prefState.selectedGoogleCalendarId ?: return
        if (!GoogleCalendarSyncManager.hasCalendarPermissions(getApplication())) return
        viewModelScope.launch {
            runCatching {
                val snap = service.getSnapshot()
                val report = GoogleCalendarSyncManager.syncWithVault(
                    context = getApplication(),
                    tasks = snap.tasks,
                    calendarId = calId,
                    removeCompleted = prefState.removeCompletedFromCalendar,
                    service = service
                )
                val updated = if (report.pulledToVault > 0) service.refresh() else snap
                applySnapshotToState(updated)
                _uiState.update { it.copy(lastCalendarSyncSummary = report.summary(), infoMessage = report.summary()) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Google Calendar sync failed") }
            }
        }
    }

    fun handleDeepLink(uri: Uri) {
        if (!uri.scheme.equals("taskforge", ignoreCase = true)) return
        val segments = uri.pathSegments.orEmpty()
        val first = segments.firstOrNull()?.lowercase()
        val second = segments.getOrNull(1)

        when {
            first == "quick-add" -> openQuickCapture(true, uri.getQueryParameter("text").orEmpty())
            first == "new-task" -> {
                val title = uri.getQueryParameter("title").orEmpty()
                if (title.isBlank()) {
                    openQuickCapture(true)
                } else {
                    val base = QuickCaptureParser.parse(title)
                    val req = base.copy(
                        dueDate = uri.getQueryParameter("dueDate") ?: base.dueDate,
                        scheduledDate = uri.getQueryParameter("scheduledDate") ?: base.scheduledDate,
                        startDate = uri.getQueryParameter("startDate") ?: base.startDate,
                        project = uri.getQueryParameter("project") ?: base.project
                    )
                    createTask(req)
                }
            }
            first == "space" && !second.isNullOrBlank() -> openSpaceInTasks(second)
            first == "today" -> openSpaceInTasks("today")
            first == "inbox" -> openSpaceInTasks("inbox")
            first == "kanban" -> _uiState.update { it.copy(activeTab = AppTab.KANBAN) }
            first == "settings" -> _uiState.update { it.copy(activeTab = AppTab.SETTINGS) }
            first == "projects" -> _uiState.update { it.copy(activeTab = AppTab.PROJECTS) }
            first == "project" && !second.isNullOrBlank() -> openProjectTasks(second)
            first == "tag" && !second.isNullOrBlank() -> openTagTasks(second)
            first == "context" && !second.isNullOrBlank() -> openContextTasks(second)
            first == "task" && !second.isNullOrBlank() -> {
                val found = _uiState.value.allTasks.firstOrNull {
                    it.stableId == second || it.id == second || it.id.startsWith(second) || (it.stableId?.startsWith(second) == true)
                }
                if (found != null) {
                    _uiState.update { it.copy(activeTab = AppTab.TASKS, editingTask = found) }
                } else {
                    pendingDeepLinkTaskRef = second
                    _uiState.update { it.copy(activeTab = AppTab.TASKS) }
                }
            }
            first == "search" || uri.getQueryParameter("search") == "true" -> {
                val q = uri.getQueryParameter("q").orEmpty()
                _uiState.update { recomputeDerived(it.copy(activeTab = AppTab.TASKS, searchQuery = q)) }
            }
        }
    }

    private fun recomputeDerived(state: TaskForgeUiState): TaskForgeUiState {
        val space = state.spaces.firstOrNull { it.slug == state.selectedSpaceId || it.id == state.selectedSpaceId }
        val baseTasks = if (space != null && state.selectedSpaceId != "__all__") {
            SpaceEvaluator.evaluate(space, state.allTasks, state.activeQuickFilterIds)
        } else {
            state.allTasks
        }

        var dslError: String? = null
        val searchedTasks = if (state.searchQuery.isNotBlank()) {
            val q = state.searchQuery.trim()
            val looksLikeDsl = q.contains(':') || q.contains(" AND ") || q.contains(" OR ") || q.startsWith("NOT ")
            if (looksLikeDsl) {
                try {
                    QueryEvaluator.filter(baseTasks, q, dialect = state.dialect)
                } catch (e: TaskForgeException) {
                    dslError = e.message
                    baseTasks
                }
            } else {
                baseTasks.filter { task ->
                    task.title.contains(q, ignoreCase = true) ||
                        (task.description?.contains(q, ignoreCase = true) == true) ||
                        task.effectiveProjects.any { it.contains(q, ignoreCase = true) } ||
                        task.tags.any { it.contains(q, ignoreCase = true) } ||
                        task.contexts.any { it.contains(q, ignoreCase = true) }
                }
            }
        } else {
            baseTasks
        }

        val finalFiltered = searchedTasks.filter { task ->
            val projOk = state.selectedProject.isNullOrBlank() ||
                task.effectiveProjects.any { it.equals(state.selectedProject, ignoreCase = true) }
            val tagOk = state.selectedTag.isNullOrBlank() ||
                task.tags.any { it.equals(state.selectedTag.removePrefix("#"), ignoreCase = true) }
            val ctxOk = state.selectedContext.isNullOrBlank() ||
                task.contexts.any { it.equals(state.selectedContext.removePrefix("@"), ignoreCase = true) }
            val doneOk = state.includeCompleted || state.selectedSpaceId == "__all__" ||
                space?.slug in setOf("completed-today", "cancelled", "kanban") || !task.status.isTerminal
            projOk && tagOk && ctxOk && doneOk
        }

        val effectiveGroupBy = state.listGroupByOverride
            ?: space?.primaryTaskSection?.groupBy
            ?: "none"
        val sections = SpaceEvaluator.groupTasks(
            tasks = finalFiltered,
            groupBy = effectiveGroupBy,
            ascending = space?.primaryTaskSection?.groupSortAscending
        )

        val kanban = TaskQueryEngine.buildKanban(
            tasks = state.allTasks,
            projects = state.projects,
            groupBy = state.kanbanGroupBy,
            projectFilter = state.selectedProject,
            includeCompleted = true
        )

        return state.copy(
            filteredTasks = finalFiltered,
            taskSections = sections,
            kanbanColumns = kanban,
            projectSummaries = TaskQueryEngine.summarizeProjects(state.allTasks, state.projects),
            tagSummaries = TaskQueryEngine.summarizeTags(state.allTasks),
            contextSummaries = TaskQueryEngine.summarizeContexts(state.allTasks),
            queryParseError = dslError
        )
    }
}
