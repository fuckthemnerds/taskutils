package dev.taskforge.android

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewKanban
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.taskforge.android.notifications.NotificationHelper
import dev.taskforge.android.ui.AppTab
import dev.taskforge.android.ui.CarbonBottomNavBar
import dev.taskforge.android.ui.CarbonDivider
import dev.taskforge.android.ui.CarbonNavItem
import dev.taskforge.android.ui.CarbonTokens
import dev.taskforge.android.ui.KanbanScreen
import dev.taskforge.android.ui.ProjectsScreen
import dev.taskforge.android.ui.QuickCaptureSheet
import dev.taskforge.android.ui.SettingsScreen
import dev.taskforge.android.ui.SpaceEditorSheet
import dev.taskforge.android.ui.TaskEditorSheet
import dev.taskforge.android.ui.TaskForgeTheme
import dev.taskforge.android.ui.TaskForgeViewModel
import dev.taskforge.android.ui.TasksScreen

class MainActivity : ComponentActivity() {
    private val viewModel: TaskForgeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        NotificationHelper.ensureChannels(this)
        intent?.data?.let { viewModel.handleDeepLink(it) }

        setContent {
            TaskForgeTheme {
                TaskForgeApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let { viewModel.handleDeepLink(it) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskForgeApp(viewModel: TaskForgeViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.markNotificationPermissionPrompted()
        if (granted) {
            viewModel.rescheduleReminders()
        }
    }

    LaunchedEffect(
        state.hasVaultConnected,
        state.preferences.notificationsEnabled,
        state.preferences.notificationPermissionPrompted
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            state.hasVaultConnected &&
            state.preferences.notificationsEnabled &&
            !state.preferences.notificationPermissionPrompted &&
            !NotificationHelper.hasNotificationPermission(context)
        ) {
            viewModel.markNotificationPermissionPrompted()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    BackHandler(enabled = state.canNavigateBack) {
        viewModel.navigateBack()
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            viewModel.onVaultSelected(uri)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && state.hasVaultConnected) {
                viewModel.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissError()
        }
    }

    LaunchedEffect(state.infoMessage) {
        state.infoMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissInfo()
        }
    }

    Scaffold(
        containerColor = CarbonTokens.Background,
        contentColor = CarbonTokens.TextPrimary,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RectangleShape,
                    containerColor = CarbonTokens.Layer02,
                    contentColor = CarbonTokens.TextPrimary,
                    actionColor = CarbonTokens.InteractiveOnDark
                )
            }
        },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = "TASKER",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = CarbonTokens.Layer01,
                        titleContentColor = CarbonTokens.TextPrimary,
                        actionIconContentColor = CarbonTokens.TextSecondary
                    ),
                    actions = {
                        if (state.hasVaultConnected) {
                            IconButton(onClick = { viewModel.refreshVault() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Rescan vault")
                            }
                        }
                    }
                )
                CarbonDivider()
            }
        },
        floatingActionButton = {
            if (state.hasVaultConnected && state.activeTab != AppTab.SETTINGS) {
                FloatingActionButton(
                    onClick = { viewModel.openQuickCapture(true) },
                    shape = RectangleShape,
                    containerColor = CarbonTokens.Interactive,
                    contentColor = CarbonTokens.TextOnColor,
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 0.dp,
                        pressedElevation = 0.dp,
                        focusedElevation = 0.dp,
                        hoveredElevation = 0.dp
                    )
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Quick capture task")
                }
            }
        },
        bottomBar = {
            val navItems = remember {
                AppTab.entries.map { tab ->
                    val icon = when (tab) {
                        AppTab.TASKS -> Icons.Default.CheckBox
                        AppTab.PROJECTS -> Icons.Default.FolderSpecial
                        AppTab.KANBAN -> Icons.Default.ViewKanban
                        AppTab.SETTINGS -> Icons.Default.Settings
                    }
                    CarbonNavItem(key = tab, label = tab.label, icon = icon)
                }
            }
            CarbonBottomNavBar(
                items = navItems,
                selectedKey = state.activeTab,
                onSelect = viewModel::selectTab
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (state.activeTab) {
                AppTab.TASKS -> TasksScreen(
                    state = state,
                    onPickVault = { folderPickerLauncher.launch(null) },
                    onNavigateBack = { viewModel.navigateBack() },
                    onSpaceSelect = viewModel::selectSpace,
                    onQuickFilterToggle = viewModel::toggleQuickFilter,
                    onGroupByOverride = viewModel::setListGroupByOverride,
                    onProjectSelect = viewModel::setProjectFilter,
                    onTagSelect = viewModel::setTagFilter,
                    onContextSelect = viewModel::setContextFilter,
                    onSearchChange = viewModel::setSearchQuery,
                    onToggleCompletedVisible = viewModel::setIncludeCompleted,
                    onUpdateTaskStatus = viewModel::setTaskStatus,
                    onEditTask = viewModel::openTaskEditor,
                    onToggleSelectTask = viewModel::toggleTaskSelection,
                    onSelectAll = viewModel::selectAllFiltered,
                    onClearSelection = viewModel::clearSelection,
                    onBulkComplete = viewModel::bulkCompleteSelected,
                    onBulkUpdate = viewModel::bulkUpdateSelected,
                    onBulkDelete = viewModel::bulkDeleteSelected
                )
                AppTab.PROJECTS -> ProjectsScreen(
                    state = state,
                    onPickVault = { folderPickerLauncher.launch(null) },
                    onOpenProjectTasks = viewModel::openProjectTasks,
                    onOpenProjectKanban = viewModel::openProjectKanban,
                    onSelectSpace = viewModel::openSpaceInTasks,
                    onNewSpace = viewModel::openNewSpaceCreator,
                    onEditSpace = viewModel::openSpaceEditor,
                    onDeleteSpace = viewModel::deleteSpace,
                    onOpenTagTasks = viewModel::openTagTasks,
                    onOpenContextTasks = viewModel::openContextTasks
                )
                AppTab.KANBAN -> KanbanScreen(
                    state = state,
                    onPickVault = { folderPickerLauncher.launch(null) },
                    onGroupByChange = viewModel::setKanbanGroupBy,
                    onProjectFilterChange = viewModel::setProjectFilter,
                    onMoveTask = { task, mutation -> viewModel.updateTask(task.id, mutation) },
                    onEditTask = viewModel::openTaskEditor,
                    onQuickAddInColumn = { seed -> viewModel.openQuickCapture(true, seed) }
                )
                AppTab.SETTINGS -> SettingsScreen(
                    state = state,
                    onPickVault = { folderPickerLauncher.launch(null) },
                    onRescanNow = viewModel::refreshVault,
                    onInitializeVaultSettings = viewModel::initializeVaultSettings,
                    onSetDirectVaultPath = viewModel::setDirectVaultPath,
                    onSetPreferDirectAccess = viewModel::setPreferDirectAccess,
                    onUpdateDefaultCapture = viewModel::updateDefaultCapture,
                    onUpdateNotifications = viewModel::updateNotifications,
                    onUpdateDailyBriefing = viewModel::updateDailyBriefing,
                    onSendTestReminder = viewModel::sendTestReminder,
                    onRefreshCalendars = viewModel::refreshAvailableCalendars,
                    onConfigureGoogleCalendarSync = viewModel::configureGoogleCalendarSync,
                    onSyncGoogleCalendarNow = viewModel::syncGoogleCalendarNow
                )
            }
        }
    }

    if (state.showQuickCapture) {
        QuickCaptureSheet(
            allTasks = state.allTasks,
            spaces = state.spaces,
            projects = state.projects,
            projectSummaries = state.projectSummaries,
            tagSummaries = state.tagSummaries,
            contextSummaries = state.contextSummaries,
            defaultInline = state.preferences.defaultCaptureInline,
            defaultInlineFile = state.preferences.defaultInlineFile,
            initialText = state.quickCaptureInitialText,
            activeSpaceName = state.activeSpace?.name,
            onDismiss = { viewModel.openQuickCapture(false) },
            onCreate = { req ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    state.preferences.notificationsEnabled &&
                    (!req.reminderAt.isNullOrBlank() || !req.dueDate.isNullOrBlank() || !req.scheduledDate.isNullOrBlank()) &&
                    !NotificationHelper.hasNotificationPermission(context)
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.createTask(req)
            },
            onEditTask = { task ->
                viewModel.openQuickCapture(false)
                viewModel.openTaskEditor(task)
            },
            onUpdateTaskStatus = viewModel::setTaskStatus,
            onOpenProject = { proj ->
                viewModel.openQuickCapture(false)
                viewModel.openProjectTasks(proj)
            },
            onOpenSpace = { slug ->
                viewModel.openQuickCapture(false)
                viewModel.openSpaceInTasks(slug)
            },
            onOpenTag = { tag ->
                viewModel.openQuickCapture(false)
                viewModel.openTagTasks(tag)
            },
            onSearchInTasks = { query ->
                viewModel.openQuickCapture(false)
                viewModel.selectTab(AppTab.TASKS)
                viewModel.setSearchQuery(query)
            }
        )
    }

    state.editingTask?.let { task ->
        TaskEditorSheet(
            task = task,
            allTasks = state.allTasks,
            projects = state.projects,
            projectSummaries = state.projectSummaries,
            tagSummaries = state.tagSummaries,
            contextSummaries = state.contextSummaries,
            customProperties = state.properties,
            preferences = state.preferences,
            onDismiss = { viewModel.openTaskEditor(null) },
            onSave = { taskId, mutation ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    state.preferences.notificationsEnabled &&
                    (!mutation.reminderAt.isNullOrBlank() || !mutation.dueDate.isNullOrBlank() || !mutation.scheduledDate.isNullOrBlank()) &&
                    !NotificationHelper.hasNotificationPermission(context)
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.updateTask(taskId, mutation)
            },
            onArchive = viewModel::archiveTask,
            onDelete = viewModel::deleteTask,
            onConvertFormat = viewModel::convertTaskFormat,
            onAddSubtask = viewModel::addSubtask,
            onUpdateSubtaskStatus = viewModel::setTaskStatus,
            onShowMessage = viewModel::showInfo
        )
    }

    if (state.showNewSpaceSheet || state.editingSpace != null) {
        SpaceEditorSheet(
            existingSpace = state.editingSpace,
            projects = state.projects,
            onDismiss = viewModel::closeSpaceEditor,
            onSave = viewModel::saveSpace
        )
    }
}
