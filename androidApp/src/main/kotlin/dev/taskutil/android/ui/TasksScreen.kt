package dev.taskutil.android.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskMutation
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskSource
import dev.taskutil.core.model.TaskStatus
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TasksScreen(
    state: TaskUtilUiState,
    onPickVault: () -> Unit,
    onNavigateBack: () -> Unit = {},
    onSpaceSelect: (String) -> Unit,
    onQuickFilterToggle: (String) -> Unit,
    onGroupByOverride: (String?) -> Unit,
    onProjectSelect: (String?) -> Unit,
    onTagSelect: (String?) -> Unit,
    onContextSelect: (String?) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleCompletedVisible: (Boolean) -> Unit,
    onUpdateTaskStatus: (TaskItem, TaskStatus) -> Unit,
    onEditTask: (TaskItem) -> Unit,
    onToggleSelectTask: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onBulkComplete: () -> Unit,
    onBulkUpdate: (TaskMutation) -> Unit,
    onBulkDelete: () -> Unit,
    onSaveProjectSettings: (String, String?, String?) -> Unit = { _, _, _ -> }
) {
    if (!state.hasVaultConnected) {
        VaultConnectPlaceholder(onPickVault = onPickVault)
        return
    }

    val projectColorMap = remember(state.projects) {
        state.projects.associate { it.name.lowercase() to parseHexColor(it.colorHex) }
    }
    val projectIconMap = remember(state.projects, state.projectSummaries) {
        buildMap {
            state.projects.forEach { proj ->
                if (!proj.icon.isNullOrBlank()) put(proj.name.lowercase(), proj.icon!!)
            }
            state.projectSummaries.forEach { bucket ->
                if (!bucket.icon.isNullOrBlank()) put(bucket.name.lowercase(), bucket.icon!!)
            }
        }
    }
    val childrenByParent = remember(state.allTasks) {
        state.allTasks.filter { !it.parent.isNullOrBlank() }
            .groupBy { it.parent!!.lowercase() }
    }
    val expandedParents = remember { mutableStateMapOf<String, Boolean>() }
    val collapsedSections = remember { mutableStateMapOf<String, Boolean>() }
    var showFiltersBox by remember { mutableStateOf(false) }
    var showBulkDatePicker by remember { mutableStateOf(false) }
    var showBulkPriorityMenu by remember { mutableStateOf(false) }
    var showProjectSettings by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UiTokens.Background)
    ) {
        if (state.isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = UiTokens.Interactive,
                trackColor = UiTokens.Layer02
            )
        }

        if (state.isQuarantined) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .height(IntrinsicSize.Min)
                    .background(UiTokens.ErrorSurface, RectangleShape)
                    .border(UiTokens.BorderWidth, UiTokens.SupportError, RectangleShape)
            ) {
                Box(
                    modifier = Modifier
                        .width(UiTokens.BannerAccentBarWidth)
                        .fillMaxHeight()
                        .background(UiTokens.SupportError)
                )
                Text(
                    text = "Settings quarantined: ${state.quarantineMessage ?: "Invalid settings.json"}. Writes are paused.",
                    style = MaterialTheme.typography.bodySmall,
                    color = UiTokens.ErrorText,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (state.selectedTaskIds.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(IntrinsicSize.Min)
                    .background(UiTokens.Layer02, RectangleShape)
                    .border(UiTokens.BorderWidth, UiTokens.Interactive, RectangleShape)
            ) {
                Box(
                    modifier = Modifier
                        .width(UiTokens.BannerAccentBarWidth)
                        .fillMaxHeight()
                        .background(UiTokens.Interactive)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${state.selectedTaskIds.size} SELECTED",
                        style = UiMonoStyle,
                        color = UiTokens.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onSelectAll, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select all", tint = UiTokens.TextPrimary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onBulkComplete, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.DoneAll, contentDescription = "Complete selected", tint = UiTokens.SuccessText, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { showBulkDatePicker = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Event, contentDescription = "Set due date", tint = UiTokens.InteractiveOnDark, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { showBulkPriorityMenu = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Flag, contentDescription = "Set priority", tint = UiTokens.WarningText, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onBulkDelete, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete selected",
                                tint = UiTokens.ErrorText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onClearSelection, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Clear selection", tint = UiTokens.TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Filter tasks or query (due:today, #tag)") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            isError = state.queryParseError != null,
            supportingText = state.queryParseError?.let { err -> { Text(err, color = UiTokens.ErrorText) } },
            singleLine = true,
            shape = RectangleShape,
            colors = uiTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )

        val inProjectView = state.isInsideProjectView && !state.selectedProject.isNullOrBlank()

        if (inProjectView) {
            val projName = state.selectedProject!!
            val projColor = projectColorMap[projName.lowercase()] ?: UiTokens.Interactive
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .background(UiTokens.Layer01, RectangleShape)
                    .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Projects",
                        tint = UiTokens.InteractiveOnDark,
                        modifier = Modifier.size(18.dp)
                    )
                }
                UiProjectIcon(
                    color = projColor,
                    icon = projectIconMap[projName.lowercase()],
                    boxSize = 18.dp
                )
                Text(
                    text = projName.uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp,
                    color = UiTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { showProjectSettings = true },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Project settings",
                        tint = UiTokens.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        val activeFilterLabels = remember(
            state.selectedProject,
            state.selectedTag,
            state.selectedContext,
            state.includeCompleted,
            state.activeQuickFilterIds,
            state.activeSpace,
            inProjectView
        ) {
            buildList {
                if (!inProjectView && !state.selectedProject.isNullOrBlank()) add(state.selectedProject!!)
                if (!state.selectedTag.isNullOrBlank()) add("#${state.selectedTag}")
                if (!state.selectedContext.isNullOrBlank()) add("@${state.selectedContext}")
                if (state.includeCompleted) add("Show Done")
                val qfMap = state.activeSpace?.quickFilterGroups?.associateBy { it.id }.orEmpty()
                state.activeQuickFilterIds.forEach { qid ->
                    add(qfMap[qid]?.name ?: qid)
                }
            }
        }
        val activeFilterCount = activeFilterLabels.size

        // Uniform 36.dp Control Row: View + Group (+ Show Done inside Project view, or Filters toggle outside Project view)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val currentViewName = if (state.selectedSpaceId == "__all__") {
                "All Tasks"
            } else {
                state.activeSpace?.name ?: "Today"
            }
            UiQuickPropertyPill(
                defaultLabel = "View",
                activeValue = currentViewName,
                isDefault = state.selectedSpaceId == "today",
                showPlusOnDefault = false
            ) { dismiss ->
                state.spaces.filterNot { it.hidden }.forEach { sp ->
                    val isSel = state.selectedSpaceId == sp.slug || state.selectedSpaceId == sp.id
                    UiDropdownMenuItem(
                        text = sp.name,
                        selected = isSel
                    ) {
                        dismiss()
                        onSpaceSelect(sp.slug)
                    }
                }
                UiDropdownMenuItem(
                    text = "All Tasks",
                    selected = state.selectedSpaceId == "__all__",
                    trailingCount = state.overdueCount.takeIf { it > 0 }
                ) {
                    dismiss()
                    onSpaceSelect("__all__")
                }
            }

            val activeGroupLabel = when (state.listGroupByOverride?.lowercase()) {
                "none" -> "None"
                "happensdate" -> "Date"
                "priority" -> "Priority"
                "status" -> "Status"
                "project" -> "Project"
                "tag" -> "Tag"
                "file" -> "File"
                else -> "Auto"
            }
            UiQuickPropertyPill(
                defaultLabel = "Group",
                activeValue = activeGroupLabel,
                isDefault = state.listGroupByOverride == null,
                showPlusOnDefault = false
            ) { dismiss ->
                listOf(
                    null to "Space Default",
                    "none" to "None (Flat)",
                    "happensDate" to "Date",
                    "priority" to "Priority",
                    "status" to "Status",
                    "project" to "Project",
                    "tag" to "Tag",
                    "file" to "File"
                ).forEach { (key, label) ->
                    UiDropdownMenuItem(
                        text = label,
                        selected = state.listGroupByOverride == key
                    ) {
                        dismiss()
                        onGroupByOverride(key)
                    }
                }
            }

            if (inProjectView) {
                UiTogglePill(
                    label = "Show Done",
                    selected = state.includeCompleted,
                    onClick = { onToggleCompletedVisible(!state.includeCompleted) }
                )
            } else {
                val filterPillText = when (activeFilterCount) {
                    0 -> "Filters"
                    1 -> activeFilterLabels.first()
                    else -> "$activeFilterCount Filters"
                }
                UiTogglePill(
                    label = filterPillText,
                    selected = activeFilterCount > 0 || showFiltersBox,
                    onClick = { showFiltersBox = !showFiltersBox },
                    trailingContent = {
                        Icon(
                            imageVector = if (showFiltersBox) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle filters",
                            tint = if (activeFilterCount > 0) UiTokens.InteractiveOnDark else UiTokens.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }

        // Expand-on-click Filters Box (hidden when inside a dedicated Project view)
        if (!inProjectView && showFiltersBox) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .background(UiTokens.Layer01, RectangleShape)
                    .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.projects.isNotEmpty() || state.projectSummaries.isNotEmpty()) {
                        UiProjectDropdownPill(
                            selectedProject = state.selectedProject,
                            projects = state.projects,
                            projectSummaries = state.projectSummaries,
                            allowClear = true,
                            label = "Project",
                            compactDefault = true,
                            onSelect = onProjectSelect
                        )
                    }

                    if (state.allTags.isNotEmpty()) {
                        val sortedTags = remember(state.tagSummaries, state.allTags) {
                            if (state.tagSummaries.isNotEmpty()) {
                                state.tagSummaries
                                    .sortedWith(
                                        compareByDescending<dev.taskutil.core.service.MetadataBucket> { it.openCount + it.completedCount }
                                            .thenBy { it.name.lowercase() }
                                    )
                                    .map { it.name to (it.openCount + it.completedCount) }
                            } else {
                                state.allTags.map { it to 0 }
                            }
                        }
                        UiQuickPropertyPill(
                            defaultLabel = "Tag",
                            activeValue = "#${state.selectedTag.orEmpty()}",
                            isDefault = state.selectedTag.isNullOrBlank()
                        ) { dismiss ->
                            UiDropdownMenuItem(
                                text = "All Tags",
                                selected = state.selectedTag.isNullOrBlank()
                            ) {
                                dismiss()
                                onTagSelect(null)
                            }
                            sortedTags.forEach { (tag, count) ->
                                UiDropdownMenuItem(
                                    text = "#$tag",
                                    selected = state.selectedTag.equals(tag, ignoreCase = true),
                                    trailingCount = count.takeIf { it > 0 }
                                ) {
                                    dismiss()
                                    onTagSelect(tag)
                                }
                            }
                        }
                    }

                    if (state.allContexts.isNotEmpty()) {
                        val sortedContexts = remember(state.contextSummaries, state.allContexts) {
                            if (state.contextSummaries.isNotEmpty()) {
                                state.contextSummaries
                                    .sortedWith(
                                        compareByDescending<dev.taskutil.core.service.MetadataBucket> { it.openCount + it.completedCount }
                                            .thenBy { it.name.lowercase() }
                                    )
                                    .map { it.name to (it.openCount + it.completedCount) }
                            } else {
                                state.allContexts.map { it to 0 }
                            }
                        }
                        UiQuickPropertyPill(
                            defaultLabel = "Context",
                            activeValue = "@${state.selectedContext.orEmpty()}",
                            isDefault = state.selectedContext.isNullOrBlank()
                        ) { dismiss ->
                            UiDropdownMenuItem(
                                text = "All Contexts",
                                selected = state.selectedContext.isNullOrBlank()
                            ) {
                                dismiss()
                                onContextSelect(null)
                            }
                            sortedContexts.forEach { (ctx, count) ->
                                UiDropdownMenuItem(
                                    text = "@$ctx",
                                    selected = state.selectedContext.equals(ctx, ignoreCase = true),
                                    trailingCount = count.takeIf { it > 0 }
                                ) {
                                    dismiss()
                                    onContextSelect(ctx)
                                }
                            }
                        }
                    }

                    UiTogglePill(
                        label = "Show Done",
                        selected = state.includeCompleted,
                        onClick = { onToggleCompletedVisible(!state.includeCompleted) }
                    )
                }

                val qfs = state.activeSpace?.quickFilterGroups.orEmpty()
                if (qfs.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        qfs.forEach { qf ->
                            val selected = qf.id in state.activeQuickFilterIds
                            UiTogglePill(
                                label = qf.name,
                                selected = selected,
                                onClick = { onQuickFilterToggle(qf.id) }
                            )
                        }
                    }
                }
            }
        }

        if (state.filteredTasks.isEmpty()) {
            val isFiltered = state.searchQuery.isNotBlank() || activeFilterCount > 0
            val emptyTitle = if (isFiltered) {
                "No matching tasks"
            } else {
                "Nothing in ${state.activeSpace?.name ?: "All Tasks"}"
            }
            val emptyHint = if (isFiltered) {
                "Clear your search or adjust the active filters to see tasks."
            } else {
                "Tap + to capture a task into this view."
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .background(UiTokens.Layer01, RectangleShape)
                        .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                ) {
                    Box(
                        modifier = Modifier
                            .width(UiTokens.AccentBarWidth)
                            .fillMaxHeight()
                            .background(UiTokens.Interactive)
                    )
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = emptyTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = UiTokens.TextPrimary
                        )
                        Text(
                            text = emptyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    }
                }
            }
        } else {
            val showHeaders = state.taskSections.size > 1 ||
                (state.taskSections.size == 1 && state.taskSections.first().key != "__flat__")
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.taskSections.forEach { section ->
                    val isSectionCollapsed = collapsedSections[section.key] == true
                    if (showHeaders) {
                        item(key = "sec-hdr-${section.key}") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { collapsedSections[section.key] = !isSectionCollapsed }
                                    .padding(top = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        val isOverdueSec = section.key == "0000_overdue"
                                        Text(
                                            text = section.title.uppercase(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.6.sp,
                                            color = if (isOverdueSec) UiTokens.ErrorText else UiTokens.InteractiveOnDark,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        UiBadge(
                                            text = "${section.tasks.size}",
                                            containerColor = if (isOverdueSec) UiTokens.ErrorSurface else UiTokens.Layer02,
                                            contentColor = if (isOverdueSec) UiTokens.ErrorText else UiTokens.TextPrimary,
                                            borderColor = if (isOverdueSec) UiTokens.SupportError else UiTokens.BorderSubtle
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        imageVector = if (isSectionCollapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                        contentDescription = null,
                                        tint = UiTokens.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                UiDivider()
                            }
                        }
                    }

                    if (!isSectionCollapsed) {
                        items(section.tasks, key = { "${section.key}:${it.id}" }) { task ->
                            val subtasks = childrenByParent[task.title.lowercase()].orEmpty() +
                                (task.stableId?.let { sid -> childrenByParent[sid.lowercase()] }.orEmpty())
                            val distinctSubtasks = subtasks.distinctBy { it.id }
                            val isExpanded = expandedParents[task.id] ?: false
                            val isSelected = task.id in state.selectedTaskIds
                            TaskCard(
                                task = task,
                                projectColor = task.project?.let { projectColorMap[it.lowercase()] },
                                projectIcon = task.project?.let { projectIconMap[it.lowercase()] },
                                subtasks = distinctSubtasks,
                                expanded = isExpanded,
                                isSelected = isSelected,
                                onToggleExpand = { expandedParents[task.id] = !isExpanded },
                                onUpdateStatus = { newStatus -> onUpdateTaskStatus(task, newStatus) },
                                onClick = {
                                    if (state.selectedTaskIds.isNotEmpty()) {
                                        onToggleSelectTask(task.id)
                                    } else {
                                        onEditTask(task)
                                    }
                                },
                                onLongClick = { onToggleSelectTask(task.id) },
                                onClickProject = { p -> onProjectSelect(if (state.selectedProject.equals(p, true)) null else p) },
                                onClickTag = { t -> onTagSelect(if (state.selectedTag.equals(t, true)) null else t) },
                                onClickContext = { c -> onContextSelect(if (state.selectedContext.equals(c, true)) null else c) },
                                onClickSubtask = onEditTask,
                                onUpdateSubtaskStatus = onUpdateTaskStatus
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBulkPriorityMenu) {
        UiBottomPickerSheet(
            title = "Set Priority",
            onDismiss = { showBulkPriorityMenu = false }
        ) {
            TaskPriority.entries.forEach { prio ->
                UiDropdownMenuItem(
                    text = prio.displayName,
                    leadingContent = { UiPriorityIcon(priority = prio) }
                ) {
                    showBulkPriorityMenu = false
                    onBulkUpdate(TaskMutation(priority = prio))
                }
            }
        }
    }

    if (showBulkDatePicker) {
        TaskDatePickerDialog(
            initialDate = null,
            onDismiss = { showBulkDatePicker = false },
            onConfirm = { dateStr ->
                showBulkDatePicker = false
                onBulkUpdate(TaskMutation(dueDate = dateStr))
            }
        )
    }

    if (showProjectSettings && state.isInsideProjectView && !state.selectedProject.isNullOrBlank()) {
        val projName = state.selectedProject!!
        val currentHex = state.projects.firstOrNull { it.name.equals(projName, ignoreCase = true) }?.colorHex
            ?: state.projectSummaries.firstOrNull { it.name.equals(projName, ignoreCase = true) }?.colorHex
        UiProjectSettingsSheet(
            projectName = projName,
            currentColorHex = currentHex,
            currentIcon = projectIconMap[projName.lowercase()],
            onDismiss = { showProjectSettings = false },
            onSave = { colorHex, icon -> onSaveProjectSettings(projName, colorHex, icon) }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun TaskCard(
    task: TaskItem,
    projectColor: Color?,
    projectIcon: String? = null,
    subtasks: List<TaskItem> = emptyList(),
    expanded: Boolean = false,
    isSelected: Boolean = false,
    onToggleExpand: () -> Unit = {},
    onUpdateStatus: (TaskStatus) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onClickProject: (String) -> Unit = {},
    onClickTag: (String) -> Unit = {},
    onClickContext: (String) -> Unit = {},
    onClickSubtask: (TaskItem) -> Unit = {},
    onUpdateSubtaskStatus: (TaskItem, TaskStatus) -> Unit = { _, _ -> }
) {
    val todayStr = remember { LocalDate.now().toString() }
    val isOverdue = !task.status.isTerminal && task.dueDate != null && task.dueDate!! < todayStr

    val accentColor = when {
        isOverdue -> UiTokens.SupportError
        isSelected -> UiTokens.Interactive
        else -> projectColor
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RectangleShape,
        border = uiBorderStroke(
            color = if (isSelected) UiTokens.Interactive else UiTokens.BorderSubtle
        ),
        colors = uiCardColors(
            containerColor = when {
                isSelected -> UiTokens.InfoSurface
                task.status.isTerminal -> UiTokens.Background
                else -> UiTokens.Layer01
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            if (accentColor != null) {
                Box(
                    modifier = Modifier
                        .width(UiTokens.AccentBarWidth)
                        .fillMaxHeight()
                        .background(accentColor)
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    UiTaskStatusBox(
                        status = task.status,
                        isOverdue = isOverdue,
                        boxSize = 18.dp,
                        touchTargetSize = 22.dp,
                        onStatusChange = onUpdateStatus
                    )

                    Spacer(Modifier.width(8.dp))

                    Column(modifier = Modifier.weight(1f).padding(top = 1.dp)) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (task.status.isTerminal) UiTokens.TextSecondary else UiTokens.TextPrimary,
                            textDecoration = if (task.status.isTerminal) TextDecoration.LineThrough else null,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (!task.description.isNullOrBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = task.description!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = UiTokens.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val hasMeta = !task.project.isNullOrBlank() ||
                            !task.dueDate.isNullOrBlank() ||
                            !task.scheduledDate.isNullOrBlank() ||
                            task.priority != TaskPriority.NONE ||
                            task.recurrence != null ||
                            !task.reminderAt.isNullOrBlank() ||
                            task.tags.isNotEmpty() ||
                            task.contexts.isNotEmpty() ||
                            task.props.isNotEmpty()
                        if (hasMeta) {
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                            if (!task.project.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .clickable { onClickProject(task.project!!) }
                                ) {
                                    UiProjectIcon(
                                        color = projectColor ?: UiTokens.Interactive,
                                        icon = projectIcon,
                                        boxSize = 13.dp
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = task.project!!,
                                        style = UiMonoStyle,
                                        color = UiTokens.TextSecondary
                                    )
                                }
                            }

                            if (!task.dueDate.isNullOrBlank()) {
                                val dueText = buildString {
                                    append(task.dueDate)
                                    if (!task.dueTime.isNullOrBlank()) append(" ${task.dueTime}")
                                    if (task.durationMinutes != null) append(" (${task.durationMinutes}m)")
                                }
                                UiBadge(
                                    text = dueText,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    containerColor = if (isOverdue) UiTokens.ErrorSurface else UiTokens.Layer02,
                                    contentColor = if (isOverdue) UiTokens.ErrorText else UiTokens.TextPrimary,
                                    borderColor = if (isOverdue) UiTokens.SupportError else UiTokens.BorderSubtle
                                )
                            } else if (!task.scheduledDate.isNullOrBlank()) {
                                val schedText = buildString {
                                    append("~${task.scheduledDate}")
                                    if (!task.scheduledTime.isNullOrBlank()) append(" ${task.scheduledTime}")
                                    if (task.durationMinutes != null) append(" (${task.durationMinutes}m)")
                                }
                                UiBadge(
                                    text = schedText,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    containerColor = UiTokens.WarningSurface,
                                    contentColor = UiTokens.WarningText,
                                    borderColor = UiTokens.SupportWarning.copy(alpha = 0.45f)
                                )
                            }

                            if (task.priority != TaskPriority.NONE) {
                                UiPriorityIcon(
                                    priority = task.priority,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }

                            if (task.recurrence != null) {
                                Icon(
                                    Icons.Default.Repeat,
                                    contentDescription = "Recurring",
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .size(14.dp),
                                    tint = UiTokens.InteractiveOnDark
                                )
                            }

                            if (!task.reminderAt.isNullOrBlank()) {
                                Icon(
                                    Icons.Default.Notifications,
                                    contentDescription = "Reminder set",
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .size(14.dp),
                                    tint = UiTokens.WarningText
                                )
                            }

                            task.tags.take(3).forEach { tag ->
                                Text(
                                    text = "#$tag",
                                    style = UiMonoStyle,
                                    color = UiTokens.InteractiveOnDark,
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .clickable { onClickTag(tag) }
                                )
                            }

                            task.contexts.take(2).forEach { ctx ->
                                Text(
                                    text = "@$ctx",
                                    style = UiMonoStyle,
                                    color = UiTokens.InfoText,
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .clickable { onClickContext(ctx) }
                                )
                            }

                            task.props.entries.take(2).forEach { (k, v) ->
                                val vText = (v as? JsonPrimitive)?.content ?: v.toString()
                                Text(
                                    text = "$k:$vText",
                                    style = UiMonoStyle,
                                    color = UiTokens.TextSecondary,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }
                        }
                        }
                    }

                    if (subtasks.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Row(
                            modifier = Modifier
                                .height(24.dp)
                                .background(UiTokens.Layer02, RectangleShape)
                                .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                                .clickable(onClick = onToggleExpand)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${subtasks.count { it.status.isTerminal }}/${subtasks.size}",
                                style = UiMonoStyle,
                                color = UiTokens.TextPrimary
                            )
                            Icon(
                                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Expand subtasks",
                                tint = UiTokens.TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                if (expanded && subtasks.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    UiDivider()
                    Spacer(Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        subtasks.forEach { child ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onClickSubtask(child) }
                                    .padding(vertical = 2.dp)
                            ) {
                                UiTaskStatusBox(
                                    status = child.status,
                                    boxSize = 16.dp,
                                    touchTargetSize = 24.dp,
                                    onStatusChange = { newStatus -> onUpdateSubtaskStatus(child, newStatus) }
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = child.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (child.status.isTerminal) UiTokens.TextSecondary else UiTokens.TextPrimary,
                                    textDecoration = if (child.status.isTerminal) TextDecoration.LineThrough else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VaultConnectPlaceholder(onPickVault: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(UiTokens.Background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(UiTokens.Layer01, RectangleShape)
                .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                .padding(24.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Icon(
                Icons.Default.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = UiTokens.InteractiveOnDark
            )
            Spacer(Modifier.height(16.dp))
            UiSectionEyebrow(
                text = "Local-first Markdown Vault",
                color = UiTokens.InteractiveOnDark
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Open your vault",
                style = MaterialTheme.typography.headlineSmall,
                color = UiTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Select your vault folder. TaskUtil reads and writes YAML task files and bracket-field inline Markdown tasks directly — no cloud account needed.",
                style = MaterialTheme.typography.bodyMedium,
                color = UiTokens.TextSecondary
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onPickVault,
                shape = RectangleShape,
                colors = uiPrimaryButtonColors()
            ) {
                Text("Choose vault folder")
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun TaskCardPreview() {
    TaskUtilTheme {
        TaskCard(
            task = TaskItem(
                id = "t-preview",
                title = "Ewolucja - Konst. Księstwa Warszawskiego",
                status = TaskStatus.TODO,
                priority = TaskPriority.HIGH,
                dueDate = "2026-12-11",
                project = "Uniwersytet",
                description = "Review lecture slides before seminar",
                source = TaskSource.YamlFile("Legacy/Items/Demo.md")
            ),
            projectColor = Color(0xFFA855F7),
            onUpdateStatus = {},
            onClick = {}
        )
    }
}
