package dev.taskforge.android.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.model.TaskMutation
import dev.taskforge.core.model.TaskPriority
import dev.taskforge.core.model.TaskSource
import dev.taskforge.core.model.TaskStatus
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

@Composable
fun TasksScreen(
    state: TaskForgeUiState,
    onPickVault: () -> Unit,
    onSpaceSelect: (String) -> Unit,
    onQuickFilterToggle: (String) -> Unit,
    onGroupByOverride: (String?) -> Unit,
    onProjectSelect: (String?) -> Unit,
    onTagSelect: (String?) -> Unit,
    onContextSelect: (String?) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleCompletedVisible: (Boolean) -> Unit,
    onToggleTask: (TaskItem) -> Unit,
    onEditTask: (TaskItem) -> Unit,
    onToggleSelectTask: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onBulkComplete: () -> Unit,
    onBulkUpdate: (TaskMutation) -> Unit,
    onBulkDelete: () -> Unit
) {
    if (!state.hasVaultConnected) {
        VaultConnectPlaceholder(onPickVault = onPickVault)
        return
    }

    val projectColorMap = remember(state.projects) {
        state.projects.associate { it.name.lowercase() to parseHexColor(it.colorHex) }
    }
    val childrenByParent = remember(state.allTasks) {
        state.allTasks.filter { !it.parent.isNullOrBlank() }
            .groupBy { it.parent!!.lowercase() }
    }
    val expandedParents = remember { mutableStateMapOf<String, Boolean>() }
    val collapsedSections = remember { mutableStateMapOf<String, Boolean>() }
    var showGroupMenu by remember { mutableStateOf(false) }
    var showBulkDatePicker by remember { mutableStateOf(false) }
    var showBulkPriorityMenu by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (state.isQuarantined) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "Settings quarantined: ${state.quarantineMessage ?: "Invalid settings.json"}. Writes are paused.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (state.selectedTaskIds.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${state.selectedTaskIds.size} selected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onSelectAll) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                        }
                        IconButton(onClick = onBulkComplete) {
                            Icon(Icons.Default.DoneAll, contentDescription = "Complete selected")
                        }
                        IconButton(onClick = { showBulkDatePicker = true }) {
                            Icon(Icons.Default.Event, contentDescription = "Set due date")
                        }
                        Box {
                            IconButton(onClick = { showBulkPriorityMenu = true }) {
                                Icon(Icons.Default.Flag, contentDescription = "Set priority")
                            }
                            DropdownMenu(
                                expanded = showBulkPriorityMenu,
                                onDismissRequest = { showBulkPriorityMenu = false }
                            ) {
                                TaskPriority.entries.forEach { prio ->
                                    DropdownMenuItem(
                                        text = { Text("${prio.emoji ?: ""} ${prio.displayName}".trim()) },
                                        onClick = {
                                            showBulkPriorityMenu = false
                                            onBulkUpdate(TaskMutation(priority = prio))
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = onBulkDelete) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete selected",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Default.Close, contentDescription = "Clear selection")
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search or query (status:!done due:<next7d)") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            isError = state.queryParseError != null,
            supportingText = state.queryParseError?.let { err -> { Text(err) } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        )

        // Spaces row + Group picker
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.spaces.filterNot { it.hidden }) { sp ->
                FilterChip(
                    selected = state.selectedSpaceId == sp.slug || state.selectedSpaceId == sp.id,
                    onClick = { onSpaceSelect(sp.slug) },
                    label = { Text(sp.name) }
                )
            }
            item {
                FilterChip(
                    selected = state.selectedSpaceId == "__all__",
                    onClick = { onSpaceSelect("__all__") },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("All")
                            if (state.overdueCount > 0) {
                                Spacer(Modifier.width(6.dp))
                                Badge { Text(state.overdueCount.toString()) }
                            }
                        }
                    }
                )
            }
            item {
                FilterChip(
                    selected = state.includeCompleted,
                    onClick = { onToggleCompletedVisible(!state.includeCompleted) },
                    label = { Text("Show Done") }
                )
            }
            item {
                Box {
                    val activeGroupLabel = when (state.listGroupByOverride?.lowercase()) {
                        "none" -> "Group: None"
                        "happensdate" -> "Group: Date"
                        "priority" -> "Group: Priority"
                        "status" -> "Group: Status"
                        "project" -> "Group: Project"
                        "tag" -> "Group: Tag"
                        "file" -> "Group: File"
                        else -> "Group: Auto"
                    }
                    AssistChip(
                        onClick = { showGroupMenu = true },
                        label = { Text(activeGroupLabel) }
                    )
                    DropdownMenu(
                        expanded = showGroupMenu,
                        onDismissRequest = { showGroupMenu = false }
                    ) {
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
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    showGroupMenu = false
                                    onGroupByOverride(key)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Quick filters for active Space
        val qfs = state.activeSpace?.quickFilterGroups.orEmpty()
        if (qfs.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(qfs) { qf ->
                    FilterChip(
                        selected = qf.id in state.activeQuickFilterIds,
                        onClick = { onQuickFilterToggle(qf.id) },
                        label = { Text(qf.name) }
                    )
                }
            }
        }

        // Projects, tags & contexts row
        if (state.projects.isNotEmpty() || state.allTags.isNotEmpty() || state.allContexts.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.projects) { proj ->
                    val selected = state.selectedProject.equals(proj.name, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = { onProjectSelect(if (selected) null else proj.name) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(proj.colorHex))
                            )
                        },
                        label = { Text(proj.name) }
                    )
                }
                items(state.allTags) { tag ->
                    val selected = state.selectedTag.equals(tag, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = { onTagSelect(if (selected) null else tag) },
                        label = { Text("#$tag") }
                    )
                }
                items(state.allContexts) { ctx ->
                    val selected = state.selectedContext.equals(ctx, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = { onContextSelect(if (selected) null else ctx) },
                        label = { Text("@$ctx") }
                    )
                }
            }
        }

        if (state.filteredTasks.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No tasks in ${state.activeSpace?.name ?: "All"}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { collapsedSections[section.key] = !isSectionCollapsed }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = section.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (section.key == "0000_overdue") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = "${section.tasks.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (isSectionCollapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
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
                                subtasks = distinctSubtasks,
                                expanded = isExpanded,
                                isSelected = isSelected,
                                onToggleExpand = { expandedParents[task.id] = !isExpanded },
                                onToggleComplete = { onToggleTask(task) },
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
                                onToggleSubtask = onToggleTask
                            )
                        }
                    }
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
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun TaskCard(
    task: TaskItem,
    projectColor: Color?,
    subtasks: List<TaskItem> = emptyList(),
    expanded: Boolean = false,
    isSelected: Boolean = false,
    onToggleExpand: () -> Unit = {},
    onToggleComplete: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onClickProject: (String) -> Unit = {},
    onClickTag: (String) -> Unit = {},
    onClickContext: (String) -> Unit = {},
    onClickSubtask: (TaskItem) -> Unit = {},
    onToggleSubtask: (TaskItem) -> Unit = {}
) {
    val todayStr = remember { LocalDate.now().toString() }
    val isOverdue = !task.status.isTerminal && task.dueDate != null && task.dueDate!! < todayStr

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                task.status.isTerminal -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                IconButton(
                    onClick = onToggleComplete,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (task.status.isTerminal) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = "Toggle complete",
                        tint = when {
                            task.status == TaskStatus.DONE -> MaterialTheme.colorScheme.primary
                            task.status == TaskStatus.CANCELLED -> MaterialTheme.colorScheme.outline
                            isOverdue -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                Spacer(Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        textDecoration = if (task.status.isTerminal) TextDecoration.LineThrough else null,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!task.description.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = task.description!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!task.project.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { onClickProject(task.project!!) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(projectColor ?: MaterialTheme.colorScheme.primary)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = task.project!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (!task.dueDate.isNullOrBlank()) {
                            Surface(
                                color = if (isOverdue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = buildString {
                                        append(task.dueDate)
                                        if (!task.dueTime.isNullOrBlank()) append(" ${task.dueTime}")
                                        if (task.durationMinutes != null) append(" (${task.durationMinutes}m)")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isOverdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        } else if (!task.scheduledDate.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = buildString {
                                        append("~${task.scheduledDate}")
                                        if (!task.scheduledTime.isNullOrBlank()) append(" ${task.scheduledTime}")
                                        if (task.durationMinutes != null) append(" (${task.durationMinutes}m)")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        if (task.priority != TaskPriority.NONE) {
                            Text(
                                text = task.priority.emoji ?: task.priority.displayName,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        if (task.recurrence != null) {
                            Icon(
                                Icons.Default.Repeat,
                                contentDescription = "Recurring",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (!task.reminderAt.isNullOrBlank()) {
                            Icon(
                                Icons.Default.Notifications,
                                contentDescription = "Reminder set",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                        }

                        task.tags.take(3).forEach { tag ->
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { onClickTag(tag) }
                            )
                        }

                        task.contexts.take(2).forEach { ctx ->
                            Text(
                                text = "@$ctx",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.clickable { onClickContext(ctx) }
                            )
                        }

                        task.props.entries.take(2).forEach { (k, v) ->
                            val vText = (v as? JsonPrimitive)?.content ?: v.toString()
                            Text(
                                text = "$k:$vText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (subtasks.isNotEmpty()) {
                    AssistChip(
                        onClick = onToggleExpand,
                        label = { Text("${subtasks.count { it.status.isTerminal }}/${subtasks.size}") },
                        trailingIcon = {
                            Icon(
                                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Expand subtasks",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }

            if (expanded && subtasks.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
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
                            IconButton(
                                onClick = { onToggleSubtask(child) },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = if (child.status.isTerminal) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = child.title,
                                style = MaterialTheme.typography.bodySmall,
                                textDecoration = if (child.status.isTerminal) TextDecoration.LineThrough else null
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VaultConnectPlaceholder(onPickVault: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.FolderOpen,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Connect Your Obsidian Vault",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Select your Syncthing-synced MyVault folder. TaskForge reads and writes TaskNotes task files and Dataview inline Markdown tasks directly — no cloud account needed.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onPickVault) {
            Text("Choose Vault Folder")
        }
    }
}

@Preview(showBackground = true)
@Composable
fun TaskCardPreview() {
    TaskForgeTheme {
        TaskCard(
            task = TaskItem(
                id = "t-preview",
                title = "Ewolucja - Konst. Księstwa Warszawskiego",
                status = TaskStatus.TODO,
                priority = TaskPriority.HIGH,
                dueDate = "2026-12-11",
                project = "Uniwersytet",
                description = "Review lecture slides before seminar",
                source = TaskSource.YamlFile("BeautyTasks/Items/Demo.md")
            ),
            projectColor = Color(0xFFA855F7),
            onToggleComplete = {},
            onClick = {}
        )
    }
}
