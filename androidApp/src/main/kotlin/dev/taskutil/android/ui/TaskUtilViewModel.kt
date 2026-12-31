package dev.taskutil.android.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.taskutil.android.calendar.DeviceCalendar
import dev.taskutil.android.calendar.CalendarSyncManager
import dev.taskutil.android.notifications.NotificationHelper
import dev.taskutil.android.notifications.ReminderScheduler
import dev.taskutil.android.storage.AndroidVaultStorageFactory
import dev.taskutil.android.storage.AndroidVaultSyncHelper
import dev.taskutil.android.storage.AppPreferencesState
import dev.taskutil.android.storage.VaultPreferences
import dev.taskutil.android.storage.VaultSnapshotCache
import dev.taskutil.android.widget.TaskUtilWidgetProvider
import dev.taskutil.core.config.CustomPropertyDef
import dev.taskutil.core.config.DefaultSpaces
import dev.taskutil.core.config.SettingsHealth
import dev.taskutil.core.config.SpaceDefinition
import dev.taskutil.core.config.SpaceEvaluator
import dev.taskutil.core.config.TaskSectionGroup
import dev.taskutil.core.config.VaultDialect
import dev.taskutil.core.model.KanbanColumn
import dev.taskutil.core.model.KanbanGroupBy
import dev.taskutil.core.model.NewTaskRequest
import dev.taskutil.core.model.ProjectItem
import dev.taskutil.core.model.SmartView
import dev.taskutil.core.model.TaskFilter
import dev.taskutil.core.model.TaskUtilException
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskMutation
import dev.taskutil.core.model.TaskStatus
import dev.taskutil.core.parser.QuickCaptureParser
import dev.taskutil.core.query.QueryEvaluator
import dev.taskutil.core.service.MetadataBucket
import dev.taskutil.core.service.TaskQueryEngine
import dev.taskutil.core.service.VaultSnapshot
import dev.taskutil.core.service.VaultTaskService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppTab(val label: String) {
    TASKS("Tasks"),
    PROJECTS("Projects"),
    KANBAN("Kanban"),
    SETTINGS("Settings")
}

data class TaskUtilUiState(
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
    val dialect: VaultDialect = VaultDialect.taskUtilDefaultPreset(),
    val isQuarantined: Boolean = false,
    val quarantineMessage: String? = null,
    val queryParseError: String? = null,
    val scannedFiles: Int = 0,
    val selectedProject: String? = null,
    val selectedTag: String? = null,
    val selectedContext: String? = null,
    val isInsideProjectView: Boolean = false,
    val navDepth: Int = 0,
    val searchQuery: String = "",
    val includeCompleted: Boolean = false,
    val selectedTaskIds: Set<String> = emptySet(),
    val kanbanGroupBy: KanbanGroupBy = KanbanGroupBy.STATUS,
    val kanbanColumns: List<KanbanColumn> = emptyList(),
    val availableCalendars: List<DeviceCalendar> = emptyList(),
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
    val canNavigateBack: Boolean
        get() = selectedTaskIds.isNotEmpty() || navDepth > 0 || activeTab != AppTab.TASKS
}

private data class NavHistoryEntry(
    val activeTab: AppTab,
    val selectedSpaceId: String,
    val selectedProject: String?,
    val selectedTag: String?,
    val selectedContext: String?,
    val isInsideProjectView: Boolean,
    val kanbanGroupBy: KanbanGroupBy,
    val listGroupByOverride: String?,
    val includeCompleted: Boolean,
    val searchQuery: String
)

class TaskUtilViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = VaultPreferences(application)
    private var currentService: VaultTaskService? = null
    private var currentStorageSignature: String? = null
    private var pendingDeepLinkTaskRef: String? = null
    private var lastRefreshCompletedMillis: Long = 0L
    private val navHistory = ArrayDeque<NavHistoryEntry>()

    private val _uiState = MutableStateFlow(TaskUtilUiState())
    val uiState: StateFlow<TaskUtilUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.stateFlow.collect { prefState ->
                _uiState.update { prev ->
                    val projPrefsChanged = prev.preferences.projectIcons != prefState.projectIcons ||
                        prev.preferences.projectColors != prefState.projectColors
                    val next = prev.copy(preferences = prefState)
                    if (projPrefsChanged) recomputeDerived(next, recomputeCatalogs = true) else next
                }
                val sig = computeSignature(prefState)
                if (AndroidVaultStorageFactory.hasVaultConfigured(prefState) && sig != currentStorageSignature) {
                    val cached = withContext(Dispatchers.IO) {
                        VaultSnapshotCache.load(getApplication(), sig)
                    }
                    if (cached != null) {
                        _uiState.update { state ->
                            recomputeDerived(
                                state.copy(
                                    isLoading = false,
                                    allTasks = cached.tasks,
                                    projects = cached.projects,
                                    spaces = cached.spaces,
                                    properties = cached.properties,
                                    dialect = cached.dialect,
                                    scannedFiles = cached.scannedFiles
                                )
                            )
                        }
                    }
                    connectAndRefresh(prefState, silent = cached != null)
                }
                if (CalendarSyncManager.hasCalendarPermissions(getApplication())) {
                    refreshAvailableCalendars()
                }
            }
        }
    }

    private fun computeSignature(prefState: AppPreferencesState): String =
        AndroidVaultSyncHelper.computeStorageSignature(prefState)

    @Synchronized
    private fun ensureService(prefState: AppPreferencesState = _uiState.value.preferences): VaultTaskService? {
        if (!AndroidVaultStorageFactory.hasVaultConfigured(prefState)) return null
        val sig = computeSignature(prefState)
        if (currentStorageSignature != sig || currentService == null) {
            val adapter = AndroidVaultStorageFactory.create(getApplication(), prefState) ?: return null
            currentStorageSignature = sig
            currentService = VaultTaskService(adapter)
        }
        return currentService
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
            connectAndRefresh(snapPrefs, silent = false)
        }
    }

    fun onAppResumed() {
        val snapPrefs = _uiState.value.preferences
        if (!AndroidVaultStorageFactory.hasVaultConfigured(snapPrefs)) return
        val now = System.currentTimeMillis()
        if (lastRefreshCompletedMillis > 0L && now - lastRefreshCompletedMillis < 25_000L) {
            return
        }
        viewModelScope.launch {
            connectAndRefresh(snapPrefs, silent = _uiState.value.allTasks.isNotEmpty())
        }
    }

    fun initializeVaultSettings() {
        viewModelScope.launch {
            runCatching {
                val snap = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault folder could not be opened")
                    service.initializeVaultSettings()
                }
                applySnapshotToState(snap)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to initialize settings") }
            }
        }
    }

    private suspend fun connectAndRefresh(prefState: AppPreferencesState, silent: Boolean = false) {
        if (!silent) {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        }
        runCatching {
            val sig = computeSignature(prefState)
            val snapshot = withContext(Dispatchers.IO) {
                val service = ensureService(prefState) ?: error("Vault folder could not be opened")
                var snap = service.refresh()

                if (prefState.calendarSyncEnabled &&
                    prefState.selectedCalendarId != null &&
                    CalendarSyncManager.hasCalendarPermissions(getApplication())
                ) {
                    val report = CalendarSyncManager.syncWithVault(
                        context = getApplication(),
                        tasks = snap.tasks,
                        calendarId = prefState.selectedCalendarId,
                        removeCompleted = prefState.removeCompletedFromCalendar,
                        service = service
                    )
                    if (report.pulledToVault > 0) {
                        snap = service.refresh()
                    }
                    _uiState.update { it.copy(lastCalendarSyncSummary = report.summary()) }
                }
                VaultSnapshotCache.save(getApplication(), sig, snap)
                snap
            }

            lastRefreshCompletedMillis = System.currentTimeMillis()
            ReminderScheduler.ensurePeriodicSync(getApplication())
            ReminderScheduler.scheduleAll(getApplication(), snapshot.tasks, prefState.notificationsEnabled)
            ReminderScheduler.scheduleDailyBriefing(
                context = getApplication(),
                enabled = prefState.dailyBriefingEnabled,
                notificationsEnabled = prefState.notificationsEnabled,
                hour = prefState.dailyBriefingHour,
                minute = prefState.dailyBriefingMinute
            )
            TaskUtilWidgetProvider.refreshAllWidgets(getApplication())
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

    private fun pushNavHistory(current: TaskUtilUiState) {
        val snap = NavHistoryEntry(
            activeTab = current.activeTab,
            selectedSpaceId = current.selectedSpaceId,
            selectedProject = current.selectedProject,
            selectedTag = current.selectedTag,
            selectedContext = current.selectedContext,
            isInsideProjectView = current.isInsideProjectView,
            kanbanGroupBy = current.kanbanGroupBy,
            listGroupByOverride = current.listGroupByOverride,
            includeCompleted = current.includeCompleted,
            searchQuery = current.searchQuery
        )
        if (navHistory.lastOrNull() != snap) {
            if (navHistory.size >= 25) navHistory.removeFirst()
            navHistory.addLast(snap)
        }
    }

    fun navigateBack(): Boolean {
        val current = _uiState.value
        if (current.selectedTaskIds.isNotEmpty()) {
            _uiState.update { it.copy(selectedTaskIds = emptySet()) }
            return true
        }
        if (navHistory.isNotEmpty()) {
            val prev = navHistory.removeLast()
            _uiState.update {
                recomputeDerived(
                    it.copy(
                        activeTab = prev.activeTab,
                        selectedSpaceId = prev.selectedSpaceId,
                        selectedProject = prev.selectedProject,
                        selectedTag = prev.selectedTag,
                        selectedContext = prev.selectedContext,
                        isInsideProjectView = prev.isInsideProjectView,
                        kanbanGroupBy = prev.kanbanGroupBy,
                        listGroupByOverride = prev.listGroupByOverride,
                        includeCompleted = prev.includeCompleted,
                        searchQuery = prev.searchQuery,
                        navDepth = navHistory.size,
                        selectedTaskIds = emptySet()
                    )
                )
            }
            return true
        }
        if (current.activeTab != AppTab.TASKS || current.isInsideProjectView) {
            _uiState.update {
                recomputeDerived(
                    it.copy(
                        activeTab = AppTab.TASKS,
                        isInsideProjectView = false,
                        selectedProject = if (it.isInsideProjectView) null else it.selectedProject,
                        navDepth = 0
                    )
                )
            }
            return true
        }
        return false
    }

    fun selectTab(tab: AppTab) {
        val current = _uiState.value
        if (current.activeTab == tab && !current.isInsideProjectView) return
        pushNavHistory(current)
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = tab,
                    isInsideProjectView = false,
                    selectedProject = if (tab == AppTab.TASKS && it.isInsideProjectView) null else it.selectedProject,
                    navDepth = navHistory.size
                )
            )
        }
    }

    fun selectSpace(spaceId: String) {
        val current = _uiState.value
        if (current.selectedSpaceId == spaceId) return
        pushNavHistory(current)
        _uiState.update {
            recomputeDerived(
                it.copy(
                    selectedSpaceId = spaceId,
                    activeQuickFilterIds = emptySet(),
                    selectedTaskIds = emptySet(),
                    navDepth = navHistory.size
                )
            )
        }
    }

    fun openSpaceInTasks(spaceId: String) {
        pushNavHistory(_uiState.value)
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.TASKS,
                    selectedSpaceId = spaceId,
                    activeQuickFilterIds = emptySet(),
                    selectedProject = null,
                    selectedTag = null,
                    selectedContext = null,
                    isInsideProjectView = false,
                    selectedTaskIds = emptySet(),
                    navDepth = navHistory.size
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
        _uiState.update {
            recomputeDerived(
                it.copy(
                    selectedProject = project,
                    isInsideProjectView = if (project == null) false else it.isInsideProjectView
                )
            )
        }
    }

    fun setTagFilter(tag: String?) {
        _uiState.update { recomputeDerived(it.copy(selectedTag = tag)) }
    }

    fun setContextFilter(ctx: String?) {
        _uiState.update { recomputeDerived(it.copy(selectedContext = ctx)) }
    }

    fun openProjectTasks(projectName: String) {
        pushNavHistory(_uiState.value)
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.TASKS,
                    selectedSpaceId = "__all__",
                    selectedProject = projectName,
                    selectedTag = null,
                    selectedContext = null,
                    isInsideProjectView = true,
                    includeCompleted = false,
                    navDepth = navHistory.size
                )
            )
        }
    }

    fun openProjectKanban(projectName: String) {
        pushNavHistory(_uiState.value)
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.KANBAN,
                    kanbanGroupBy = KanbanGroupBy.STATUS,
                    selectedProject = projectName,
                    isInsideProjectView = false,
                    navDepth = navHistory.size
                )
            )
        }
    }

    fun openTagTasks(tag: String) {
        pushNavHistory(_uiState.value)
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.TASKS,
                    selectedSpaceId = "__all__",
                    selectedTag = tag,
                    selectedProject = null,
                    selectedContext = null,
                    isInsideProjectView = false,
                    includeCompleted = false,
                    navDepth = navHistory.size
                )
            )
        }
    }

    fun openContextTasks(ctx: String) {
        pushNavHistory(_uiState.value)
        _uiState.update {
            recomputeDerived(
                it.copy(
                    activeTab = AppTab.TASKS,
                    selectedSpaceId = "__all__",
                    selectedContext = ctx,
                    selectedProject = null,
                    selectedTag = null,
                    isInsideProjectView = false,
                    includeCompleted = false,
                    navDepth = navHistory.size
                )
            )
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { recomputeDerived(it.copy(searchQuery = query), recomputeCatalogs = false) }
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
        val ids = _uiState.value.selectedTaskIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val snap = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    service.bulkExecute(ids = ids, query = null, deferRefresh = true) { t ->
                        val c = service.completeTaskDetailed(t.id, deferRefresh = true)
                        dev.taskutil.core.service.BulkOutcomeItem(id = c.task.stableId ?: c.task.id, ok = true, task = c.task)
                    }
                    service.getSnapshot()
                }
                afterVaultMutation(snap)
                _uiState.update { it.copy(selectedTaskIds = emptySet()) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Bulk complete failed") }
            }
        }
    }

    fun bulkUpdateSelected(mutation: TaskMutation) {
        val ids = _uiState.value.selectedTaskIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val snap = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    service.bulkExecute(ids = ids, query = null, deferRefresh = true) { t ->
                        val u = service.updateTask(t.id, mutation, deferRefresh = true)
                        dev.taskutil.core.service.BulkOutcomeItem(id = u.stableId ?: u.id, ok = true, task = u)
                    }
                    service.getSnapshot()
                }
                afterVaultMutation(snap)
                _uiState.update { it.copy(selectedTaskIds = emptySet()) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Bulk update failed") }
            }
        }
    }

    fun bulkDeleteSelected() {
        val ids = _uiState.value.selectedTaskIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                val snap = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    service.bulkExecute(ids = ids, query = null, requireAcknowledgeTrue = false, deferRefresh = true) { t ->
                        val ok = service.deleteTask(t.id, deferRefresh = true)
                        dev.taskutil.core.service.BulkOutcomeItem(id = t.stableId ?: t.id, ok = ok)
                    }
                    service.getSnapshot()
                }
                afterVaultMutation(snap)
                _uiState.update { it.copy(selectedTaskIds = emptySet()) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Bulk delete failed") }
            }
        }
    }

    fun saveSpace(space: SpaceDefinition) {
        viewModelScope.launch {
            runCatching {
                val snap = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    service.setSpace(space)
                    service.getSnapshot()
                }
                afterVaultMutation(snap)
                _uiState.update { it.copy(editingSpace = null, showNewSpaceSheet = false, selectedSpaceId = space.slug) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to save view") }
            }
        }
    }

    fun deleteSpace(slugOrId: String) {
        viewModelScope.launch {
            runCatching {
                val snap = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    service.deleteSpace(slugOrId)
                    service.getSnapshot()
                }
                afterVaultMutation(snap)
                if (_uiState.value.selectedSpaceId == slugOrId) {
                    selectSpace("today")
                }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to delete view") }
            }
        }
    }

    fun createTask(request: NewTaskRequest) {
        viewModelScope.launch {
            runCatching {
                val activeSpace = _uiState.value.activeSpace
                val (created, snapshot) = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    val c = service.createTask(request.copy(spaceId = activeSpace?.slug))
                    c to service.getSnapshot()
                }
                afterVaultMutation(snapshot, created.id)
                _uiState.update { it.copy(showQuickCapture = false, quickCaptureInitialText = "") }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to create task") }
            }
        }
    }

    fun addSubtask(parentTask: TaskItem, childTitle: String) {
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
                val snapshot = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    service.createTask(req)
                    service.getSnapshot()
                }
                afterVaultMutation(snapshot)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to create subtask") }
            }
        }
    }

    fun updateTask(taskId: String, mutation: TaskMutation) {
        viewModelScope.launch {
            runCatching {
                val (updated, snapshot) = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    val u = service.updateTask(taskId, mutation)
                    u to service.getSnapshot()
                }
                afterVaultMutation(snapshot, updated.id)
                _uiState.update { it.copy(editingTask = null) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to update task") }
            }
        }
    }

    fun convertTaskFormat(taskId: String) {
        viewModelScope.launch {
            runCatching {
                val (converted, snapshot) = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    val conv = service.convertTask(taskId)
                    conv to service.getSnapshot()
                }
                afterVaultMutation(snapshot)
                _uiState.update {
                    it.copy(
                        editingTask = converted,
                        infoMessage = "Converted to ${if (converted.isYaml) "YamlNotes file" else "Bracket inline task"}"
                    )
                }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to convert task") }
            }
        }
    }

    fun archiveTask(taskId: String) {
        viewModelScope.launch {
            runCatching {
                val snapshot = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    service.archiveTask(taskId)
                    service.getSnapshot()
                }
                afterVaultMutation(snapshot)
                _uiState.update { it.copy(editingTask = null) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to archive task") }
            }
        }
    }

    fun setTaskStatus(task: TaskItem, newStatus: TaskStatus) {
        if (task.status == newStatus) return
        // Optimistic immediate UI update
        _uiState.update { state ->
            val updatedTasks = state.allTasks.map { if (it.id == task.id) it.copy(status = newStatus) else it }
            recomputeDerived(state.copy(allTasks = updatedTasks))
        }
        viewModelScope.launch {
            runCatching {
                val snapshot = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    if (newStatus == TaskStatus.DONE && !task.status.isTerminal) {
                        service.completeTask(task.id)
                    } else {
                        service.updateTask(task.id, TaskMutation(status = newStatus))
                    }
                    service.getSnapshot()
                }
                afterVaultMutation(snapshot)
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to update status") }
            }
        }
    }

    fun toggleComplete(task: TaskItem) {
        val nextStatus = if (task.status.isTerminal) TaskStatus.TODO else TaskStatus.DONE
        setTaskStatus(task, nextStatus)
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            runCatching {
                val snapshot = withContext(Dispatchers.IO) {
                    val service = ensureService() ?: error("Vault not connected")
                    service.deleteTask(taskId)
                    service.getSnapshot()
                }
                ReminderScheduler.cancelForTask(getApplication(), taskId)
                afterVaultMutation(snapshot)
                _uiState.update { it.copy(editingTask = null) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = e.message ?: "Failed to delete task") }
            }
        }
    }

    private suspend fun afterVaultMutation(snapshot: VaultSnapshot, recentlyTouchedTaskId: String? = null) {
        val prefState = _uiState.value.preferences
        val sig = computeSignature(prefState)
        val finalSnapshot = withContext(Dispatchers.IO) {
            val service = currentService
            var snap = snapshot
            if (service != null &&
                prefState.calendarSyncEnabled &&
                prefState.selectedCalendarId != null &&
                CalendarSyncManager.hasCalendarPermissions(getApplication())
            ) {
                val report = CalendarSyncManager.syncWithVault(
                    context = getApplication(),
                    tasks = snapshot.tasks,
                    calendarId = prefState.selectedCalendarId,
                    removeCompleted = prefState.removeCompletedFromCalendar,
                    service = service
                )
                if (report.pulledToVault > 0) {
                    snap = service.refresh()
                }
                _uiState.update { it.copy(lastCalendarSyncSummary = report.summary()) }
            }
            VaultSnapshotCache.save(getApplication(), sig, snap)
            snap
        }
        lastRefreshCompletedMillis = System.currentTimeMillis()
        ReminderScheduler.scheduleAll(getApplication(), finalSnapshot.tasks, prefState.notificationsEnabled, recentlyTouchedTaskId)
        TaskUtilWidgetProvider.refreshAllWidgets(getApplication())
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
            ReminderScheduler.scheduleAll(getApplication(), _uiState.value.allTasks, enabled)
            val currentPrefs = _uiState.value.preferences
            ReminderScheduler.scheduleDailyBriefing(
                context = getApplication(),
                enabled = currentPrefs.dailyBriefingEnabled,
                notificationsEnabled = enabled,
                hour = currentPrefs.dailyBriefingHour,
                minute = currentPrefs.dailyBriefingMinute
            )
        }
    }

    fun markNotificationPermissionPrompted() {
        viewModelScope.launch {
            prefs.setNotificationPermissionPrompted(true)
        }
    }

    fun rescheduleReminders() {
        val currentPrefs = _uiState.value.preferences
        ReminderScheduler.scheduleAll(
            getApplication(),
            _uiState.value.allTasks,
            currentPrefs.notificationsEnabled
        )
        ReminderScheduler.scheduleDailyBriefing(
            context = getApplication(),
            enabled = currentPrefs.dailyBriefingEnabled,
            notificationsEnabled = currentPrefs.notificationsEnabled,
            hour = currentPrefs.dailyBriefingHour,
            minute = currentPrefs.dailyBriefingMinute
        )
    }

    fun sendTestReminder() {
        val app = getApplication<Application>()
        if (!NotificationHelper.hasNotificationPermission(app)) {
            _uiState.update { it.copy(errorMessage = "Grant Android notification permission first") }
            return
        }
        viewModelScope.launch {
            if (!_uiState.value.preferences.notificationsEnabled) {
                prefs.setNotificationsEnabled(true)
            }
            ReminderScheduler.scheduleTestReminder(app, 5_000L)
            _uiState.update { it.copy(infoMessage = "Test reminder scheduled — notification will arrive in 5 seconds") }
        }
    }

    fun updateDailyBriefing(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setDailyBriefing(enabled)
            val currentPrefs = _uiState.value.preferences
            ReminderScheduler.scheduleDailyBriefing(
                context = getApplication(),
                enabled = enabled,
                notificationsEnabled = currentPrefs.notificationsEnabled,
                hour = currentPrefs.dailyBriefingHour,
                minute = currentPrefs.dailyBriefingMinute
            )
        }
    }

    fun sendTestDailyBriefing() {
        val app = getApplication<Application>()
        if (!NotificationHelper.hasNotificationPermission(app)) {
            _uiState.update { it.copy(errorMessage = "Grant Android notification permission first") }
            return
        }
        val tasks = _uiState.value.allTasks
        val todayCount = TaskQueryEngine.filterAndSort(tasks, TaskFilter(smartView = SmartView.TODAY)).size
        val overdueCount = TaskQueryEngine.filterAndSort(tasks, TaskFilter(smartView = SmartView.OVERDUE)).size
        NotificationHelper.showDailyBriefing(app, todayCount, overdueCount, allowEmpty = true)
        _uiState.update {
            it.copy(infoMessage = "Daily briefing sent ($todayCount today, $overdueCount overdue)")
        }
    }

    fun setProjectIcon(projectName: String, icon: String?) {
        val currentColor = _uiState.value.projects.firstOrNull {
            it.name.equals(projectName, ignoreCase = true)
        }?.colorHex
        setProjectSettings(projectName, currentColor, icon)
    }

    fun setProjectSettings(projectName: String, colorHex: String?, icon: String?) {
        val cleanColor = colorHex?.trim()?.takeIf { it.isNotEmpty() }
        val cleanIcon = icon?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            prefs.setProjectSettings(projectName, cleanColor, cleanIcon)
            val service = currentService
            val hasVaultProject = _uiState.value.projects.any {
                it.name.equals(projectName, ignoreCase = true)
            }
            if (service != null && hasVaultProject) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        service.updateProjectSettings(projectName, cleanColor, cleanIcon)
                    }
                }.onSuccess { updated ->
                    if (updated) {
                        applySnapshotToState(service.getSnapshot())
                    }
                }
            }
        }
    }

    fun refreshAvailableCalendars() {
        viewModelScope.launch {
            val cals = CalendarSyncManager.listWritableCalendars(getApplication())
            _uiState.update { it.copy(availableCalendars = cals) }
            val prefState = _uiState.value.preferences
            if (prefState.calendarSyncEnabled && prefState.selectedCalendarId == null && cals.isNotEmpty()) {
                val defaultCal = cals.first()
                prefs.setCalendarSync(
                    enabled = true,
                    calendarId = defaultCal.id,
                    calendarName = defaultCal.displayName,
                    removeCompleted = prefState.removeCompletedFromCalendar
                )
            }
        }
    }

    fun configureCalendarSync(
        enabled: Boolean,
        calendarId: Long?,
        calendarName: String?,
        removeCompleted: Boolean
    ) {
        viewModelScope.launch {
            prefs.setCalendarSync(enabled, calendarId, calendarName, removeCompleted)
            if (enabled) {
                refreshAvailableCalendars()
                syncCalendarNow()
            }
        }
    }

    fun syncCalendarNow() {
        val service = currentService ?: return
        val prefState = _uiState.value.preferences
        val calId = prefState.selectedCalendarId ?: return
        if (!CalendarSyncManager.hasCalendarPermissions(getApplication())) return
        viewModelScope.launch {
            runCatching {
                val snap = service.getSnapshot()
                val report = CalendarSyncManager.syncWithVault(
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
                _uiState.update { it.copy(errorMessage = e.message ?: "Device calendar sync failed") }
            }
        }
    }

    fun handleDeepLink(uri: Uri) {
        if (!uri.scheme.equals("taskutil", ignoreCase = true)) return
        val segments = uri.pathSegments.orEmpty()
        val first = segments.firstOrNull()?.lowercase()
        val second = segments.getOrNull(1)

        when {
            first == "quick-add" -> openQuickCapture(true, uri.getQueryParameter("text").orEmpty())
            first == "new-task" -> {
                val title = uri.getQueryParameter("title")?.trim().orEmpty()
                val due = uri.getQueryParameter("dueDate")?.trim()?.takeIf { it.isNotEmpty() }
                val sched = uri.getQueryParameter("scheduledDate")?.trim()?.takeIf { it.isNotEmpty() }
                val start = uri.getQueryParameter("startDate")?.trim()?.takeIf { it.isNotEmpty() }
                val proj = uri.getQueryParameter("project")?.trim()?.takeIf { it.isNotEmpty() }
                val prefill = buildList {
                    if (title.isNotEmpty()) add(title)
                    if (due != null) add("@$due")
                    if (sched != null) add("~$sched")
                    if (start != null) add("start:$start")
                    if (proj != null) add("[[$proj]]")
                }.joinToString(" ")
                openQuickCapture(true, prefill)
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

    private fun recomputeDerived(state: TaskUtilUiState, recomputeCatalogs: Boolean = true): TaskUtilUiState {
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
                } catch (e: TaskUtilException) {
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
            val doneOk = state.includeCompleted ||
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

        val mergedProjects = if (state.preferences.projectIcons.isEmpty() && state.preferences.projectColors.isEmpty()) {
            state.projects
        } else {
            state.projects.map { proj ->
                val key = proj.name.lowercase()
                val iconOverride = state.preferences.projectIcons[key]
                val colorOverride = state.preferences.projectColors[key]
                proj.copy(
                    colorHex = colorOverride ?: proj.colorHex,
                    icon = iconOverride ?: proj.icon
                )
            }
        }

        val kanban = if (recomputeCatalogs) {
            TaskQueryEngine.buildKanban(
                tasks = state.allTasks,
                projects = mergedProjects,
                groupBy = state.kanbanGroupBy,
                projectFilter = state.selectedProject,
                includeCompleted = true
            )
        } else state.kanbanColumns

        val summaries = if (recomputeCatalogs) {
            TaskQueryEngine.summarizeProjects(state.allTasks, mergedProjects).map { bucket ->
                val key = bucket.name.lowercase()
                val iconOverride = state.preferences.projectIcons[key]
                val colorOverride = state.preferences.projectColors[key]
                bucket.copy(
                    colorHex = colorOverride ?: bucket.colorHex,
                    icon = iconOverride ?: bucket.icon
                )
            }
        } else {
            state.projectSummaries.map { bucket ->
                val key = bucket.name.lowercase()
                val iconOverride = state.preferences.projectIcons[key]
                val colorOverride = state.preferences.projectColors[key]
                bucket.copy(
                    colorHex = colorOverride ?: bucket.colorHex,
                    icon = iconOverride ?: bucket.icon
                )
            }
        }

        return state.copy(
            projects = mergedProjects,
            filteredTasks = finalFiltered,
            taskSections = sections,
            kanbanColumns = kanban,
            projectSummaries = summaries,
            tagSummaries = if (recomputeCatalogs) TaskQueryEngine.summarizeTags(state.allTasks) else state.tagSummaries,
            contextSummaries = if (recomputeCatalogs) TaskQueryEngine.summarizeContexts(state.allTasks) else state.contextSummaries,
            queryParseError = dslError
        )
    }
}
