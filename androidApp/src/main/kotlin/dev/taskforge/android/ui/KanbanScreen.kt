package dev.taskforge.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.taskforge.core.model.KanbanColumn
import dev.taskforge.core.model.KanbanGroupBy
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.model.TaskMutation
import dev.taskforge.core.model.TaskPriority
import dev.taskforge.core.model.TaskSource
import dev.taskforge.core.model.TaskStatus
import java.time.LocalDate

@Composable
fun KanbanScreen(
    state: TaskForgeUiState,
    onPickVault: () -> Unit,
    onGroupByChange: (KanbanGroupBy) -> Unit,
    onProjectFilterChange: (String?) -> Unit,
    onMoveTask: (TaskItem, TaskMutation) -> Unit,
    onEditTask: (TaskItem) -> Unit,
    onQuickAddInColumn: (String) -> Unit
) {
    if (!state.hasVaultConnected) {
        VaultConnectPlaceholder(onPickVault = onPickVault)
        return
    }

    val projectColorMap = remember(state.projects) {
        state.projects.associate { it.name.lowercase() to parseHexColor(it.colorHex) }
    }
    val collapsedCols = remember { mutableStateMapOf<String, Boolean>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CarbonTokens.Background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "KANBAN BOARD",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                color = CarbonTokens.TextPrimary
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CarbonQuickPropertyPill(
                defaultLabel = "Group",
                activeValue = state.kanbanGroupBy.label,
                isDefault = state.kanbanGroupBy == KanbanGroupBy.STATUS,
                showPlusOnDefault = false
            ) { dismiss ->
                KanbanGroupBy.entries.forEach { mode ->
                    CarbonDropdownMenuItem(
                        text = mode.label,
                        selected = state.kanbanGroupBy == mode
                    ) {
                        dismiss()
                        onGroupByChange(mode)
                    }
                }
            }

            if ((state.projects.isNotEmpty() || state.projectSummaries.isNotEmpty()) && state.kanbanGroupBy != KanbanGroupBy.PROJECT) {
                CarbonProjectDropdownPill(
                    selectedProject = state.selectedProject,
                    projects = state.projects,
                    projectSummaries = state.projectSummaries,
                    allowClear = true,
                    label = "Project",
                    compactDefault = true,
                    onSelect = onProjectFilterChange
                )
            }
        }

        LazyRow(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 6.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(state.kanbanColumns.size) { colIndex ->
                val column = state.kanbanColumns[colIndex]
                val prevCol = state.kanbanColumns.getOrNull(colIndex - 1)
                val nextCol = state.kanbanColumns.getOrNull(colIndex + 1)
                val isCollapsed = collapsedCols[column.key] == true

                KanbanColumnView(
                    column = column,
                    projectColorMap = projectColorMap,
                    collapsed = isCollapsed,
                    onToggleCollapse = { collapsedCols[column.key] = !isCollapsed },
                    canMoveLeft = prevCol != null,
                    canMoveRight = nextCol != null,
                    onMoveLeft = { task ->
                        prevCol?.let { target ->
                            onMoveTask(task, mutationForColumn(state.kanbanGroupBy, target))
                        }
                    },
                    onMoveRight = { task ->
                        nextCol?.let { target ->
                            onMoveTask(task, mutationForColumn(state.kanbanGroupBy, target))
                        }
                    },
                    onUpdateStatus = { task, newStatus ->
                        onMoveTask(task, TaskMutation(status = newStatus))
                    },
                    onEditTask = onEditTask,
                    onQuickAdd = {
                        onQuickAddInColumn(quickAddSeedForColumn(state.kanbanGroupBy, column))
                    }
                )
            }
        }
    }
}

private fun quickAddSeedForColumn(groupBy: KanbanGroupBy, col: KanbanColumn): String {
    return when (groupBy) {
        KanbanGroupBy.PROJECT -> if (col.key == "__inbox__") "" else "[[${col.key}]] "
        KanbanGroupBy.PRIORITY -> {
            val p = TaskPriority.fromString(col.key)
            if (p != TaskPriority.NONE) "!${p.yamlValue} " else ""
        }
        KanbanGroupBy.TAG -> if (col.key == "__untagged__") "" else "#${col.key} "
        KanbanGroupBy.DUE_DATE -> when (col.key) {
            "__today__" -> "@today "
            "__tomorrow__" -> "@tomorrow "
            "__next7d__" -> "@+3d "
            else -> ""
        }
        KanbanGroupBy.STATUS -> ""
    }
}

private fun mutationForColumn(groupBy: KanbanGroupBy, target: KanbanColumn): TaskMutation {
    val today = LocalDate.now()
    return when (groupBy) {
        KanbanGroupBy.STATUS -> TaskMutation(status = TaskStatus.fromAny(target.key) ?: TaskStatus.TODO)
        KanbanGroupBy.PRIORITY -> TaskMutation(priority = TaskPriority.fromString(target.key))
        KanbanGroupBy.PROJECT -> {
            if (target.key == "__inbox__") TaskMutation(clearProject = true)
            else TaskMutation(project = target.key)
        }
        KanbanGroupBy.TAG -> {
            if (target.key == "__untagged__") TaskMutation(tags = emptyList())
            else TaskMutation(addTags = listOf(target.key))
        }
        KanbanGroupBy.DUE_DATE -> when (target.key) {
            "__overdue__" -> TaskMutation(dueDate = today.minusDays(1).toString())
            "__today__" -> TaskMutation(dueDate = today.toString())
            "__tomorrow__" -> TaskMutation(dueDate = today.plusDays(1).toString())
            "__next7d__" -> TaskMutation(dueDate = today.plusDays(3).toString())
            "__later__" -> TaskMutation(dueDate = today.plusDays(14).toString())
            else -> TaskMutation(clearDueDate = true)
        }
    }
}

@Composable
fun KanbanColumnView(
    column: KanbanColumn,
    projectColorMap: Map<String, Color>,
    collapsed: Boolean = false,
    onToggleCollapse: () -> Unit = {},
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onMoveLeft: (TaskItem) -> Unit,
    onMoveRight: (TaskItem) -> Unit,
    onUpdateStatus: (TaskItem, TaskStatus) -> Unit = { _, _ -> },
    onEditTask: (TaskItem) -> Unit,
    onQuickAdd: () -> Unit = {}
) {
    if (collapsed) {
        Surface(
            modifier = Modifier
                .width(64.dp)
                .fillMaxHeight()
                .border(CarbonTokens.BorderWidth, CarbonTokens.BorderSubtle, RectangleShape)
                .clickable(onClick = onToggleCollapse),
            shape = RectangleShape,
            color = CarbonTokens.Layer01
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Default.UnfoldMore,
                    contentDescription = "Expand column",
                    tint = CarbonTokens.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                CarbonBadge(text = "${column.tasks.size}")
                Text(
                    text = column.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = CarbonTokens.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }

    Surface(
        modifier = Modifier
            .width(292.dp)
            .fillMaxHeight()
            .border(CarbonTokens.BorderWidth, CarbonTokens.BorderSubtle, RectangleShape),
        shape = RectangleShape,
        color = CarbonTokens.Layer01
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (column.colorHex != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(CarbonTokens.AccentBarWidth)
                        .background(parseHexColor(column.colorHex))
                )
            }
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        if (column.colorHex != null) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(parseHexColor(column.colorHex), RectangleShape)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = column.title.uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp,
                            color = CarbonTokens.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CarbonBadge(text = column.tasks.size.toString())
                        IconButton(onClick = onQuickAdd, modifier = Modifier.size(28.dp)) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "Add to ${column.title}",
                                tint = CarbonTokens.InteractiveOnDark,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onToggleCollapse, modifier = Modifier.size(28.dp)) {
                            Icon(
                                Icons.Default.UnfoldLess,
                                contentDescription = "Collapse column",
                                tint = CarbonTokens.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                CarbonDivider()
                Spacer(Modifier.height(10.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 72.dp)
                ) {
                    items(column.tasks, key = { it.id }) { task ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onEditTask(task) },
                            shape = RectangleShape,
                            border = carbonBorderStroke(CarbonTokens.Layer03),
                            colors = carbonCardColors(containerColor = CarbonTokens.Layer02),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CarbonTaskStatusBox(
                                        status = task.status,
                                        boxSize = 16.dp,
                                        touchTargetSize = 24.dp,
                                        onStatusChange = { newStatus -> onUpdateStatus(task, newStatus) }
                                    )
                                    Text(
                                        text = task.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = CarbonTokens.TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (task.priority != TaskPriority.NONE) {
                                        CarbonPriorityIcon(priority = task.priority)
                                    }
                                }

                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        if (!task.project.isNullOrBlank()) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(7.dp)
                                                        .background(
                                                            projectColorMap[task.project!!.lowercase()]
                                                                ?: CarbonTokens.Interactive,
                                                            RectangleShape
                                                        )
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = task.project!!,
                                                    style = CarbonMonoStyle,
                                                    color = CarbonTokens.TextSecondary
                                                )
                                            }
                                        }
                                        if (!task.dueDate.isNullOrBlank()) {
                                            Text(
                                                text = "DUE ${task.dueDate}",
                                                style = CarbonMonoStyle,
                                                color = CarbonTokens.InteractiveOnDark
                                            )
                                        }
                                    }

                                    Row {
                                        if (canMoveLeft) {
                                            IconButton(
                                                onClick = { onMoveLeft(task) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.ArrowBack,
                                                    contentDescription = "Move left",
                                                    tint = CarbonTokens.TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        if (canMoveRight) {
                                            IconButton(
                                                onClick = { onMoveRight(task) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.ArrowForward,
                                                    contentDescription = "Move right",
                                                    tint = CarbonTokens.TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun KanbanColumnPreview() {
    TaskForgeTheme {
        KanbanColumnView(
            column = KanbanColumn(
                key = "todo",
                title = "To Do",
                tasks = listOf(
                    TaskItem(
                        id = "t-1",
                        title = "Finish Obsidian Tasks parser",
                        dueDate = "2026-12-12",
                        project = "Local Server",
                        source = TaskSource.YamlFile("BeautyTasks/Items/Demo.md")
                    )
                )
            ),
            projectColorMap = emptyMap(),
            canMoveLeft = false,
            canMoveRight = true,
            onMoveLeft = {},
            onMoveRight = {},
            onEditTask = {}
        )
    }
}
