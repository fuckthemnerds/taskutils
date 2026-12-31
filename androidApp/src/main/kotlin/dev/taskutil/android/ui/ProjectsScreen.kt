package dev.taskutil.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewKanban
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.taskutil.core.config.SpaceDefinition
import dev.taskutil.core.config.SpaceEvaluator
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.service.MetadataBucket

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectsScreen(
    state: TaskUtilUiState,
    onPickVault: () -> Unit,
    onOpenProjectTasks: (String) -> Unit,
    onOpenProjectKanban: (String) -> Unit,
    onSelectSpace: (String) -> Unit,
    onNewSpace: () -> Unit,
    onEditSpace: (SpaceDefinition) -> Unit,
    onDeleteSpace: (String) -> Unit,
    onOpenTagTasks: (String) -> Unit,
    onOpenContextTasks: (String) -> Unit,
    onSaveProjectSettings: (String, String?, String?) -> Unit = { _, _, _ -> }
) {
    if (!state.hasVaultConnected) {
        VaultConnectPlaceholder(onPickVault = onPickVault)
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    val expandedProjects = remember { mutableStateMapOf<String, Boolean>() }
    val expandedSpaces = remember { mutableStateMapOf<String, Boolean>() }
    var settingsProject by remember { mutableStateOf<MetadataBucket?>(null) }

    val q = searchQuery.trim()
    val filteredProjects = remember(state.projectSummaries, q) {
        val sorted = state.projectSummaries.sortedWith(
            compareByDescending<MetadataBucket> { it.openCount }
                .thenByDescending { it.completedCount }
                .thenBy { it.name.lowercase() }
        )
        if (q.isEmpty()) sorted else sorted.filter { it.name.contains(q, ignoreCase = true) }
    }
    val filteredTags = remember(state.tagSummaries, q) {
        val sorted = state.tagSummaries.sortedByDescending { it.openCount + it.completedCount }
        if (q.isEmpty()) sorted else sorted.filter { it.name.contains(q, ignoreCase = true) }
    }
    val filteredContexts = remember(state.contextSummaries, q) {
        val sorted = state.contextSummaries.sortedByDescending { it.openCount + it.completedCount }
        if (q.isEmpty()) sorted else sorted.filter { it.name.contains(q, ignoreCase = true) }
    }
    val customSpaces = remember(state.spaces, q) {
        state.spaces
            .filterNot { it.id.startsWith("default-") }
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) || it.slug.contains(q, ignoreCase = true) }
    }
    val builtInSpaces = remember(state.spaces, q) {
        state.spaces
            .filter { it.id.startsWith("default-") }
            .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) || it.slug.contains(q, ignoreCase = true) }
    }

    val openTasksByProject = remember(state.allTasks) {
        state.allTasks
            .filter { !it.status.isTerminal && !it.project.isNullOrBlank() }
            .groupBy { it.project!!.lowercase() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UiTokens.Background)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search or Query") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            shape = RectangleShape,
            colors = uiTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Projects Section (expanded by default, individual projects expand on click)
            item(key = "sec-projects") {
                UiBoxSection(
                    title = "Projects",
                    collapsible = true,
                    initiallyExpanded = true,
                    headerTrailing = {
                        UiBadge(text = "${filteredProjects.size}")
                    }
                ) {
                    if (filteredProjects.isEmpty()) {
                        Text(
                            text = if (q.isEmpty()) "No projects yet. Assign +Project or [[Project]] on a task." else "No matching projects.",
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    } else {
                        filteredProjects.forEach { bucket ->
                            val isExpanded = expandedProjects[bucket.name] == true
                            ExpandableProjectRow(
                                bucket = bucket,
                                previewTasks = openTasksByProject[bucket.name.lowercase()].orEmpty().take(4),
                                expanded = isExpanded,
                                onToggleExpand = { expandedProjects[bucket.name] = !isExpanded },
                                onOpenSettings = { settingsProject = bucket },
                                onOpenTasks = { onOpenProjectTasks(bucket.name) },
                                onOpenKanban = { onOpenProjectKanban(bucket.name) }
                            )
                        }
                    }
                }
            }

            // 2. Tags Section (expand on click)
            item(key = "sec-tags-$q") {
                UiBoxSection(
                    title = "Tags (#)",
                    collapsible = true,
                    initiallyExpanded = q.isNotEmpty() && filteredTags.isNotEmpty(),
                    headerTrailing = {
                        UiBadge(text = "${filteredTags.size}")
                    }
                ) {
                    if (filteredTags.isEmpty()) {
                        Text(
                            text = "No matching tags.",
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            filteredTags.forEach { bucket ->
                                MetadataChipCard(
                                    label = "#${bucket.name}",
                                    bucket = bucket,
                                    onClick = { onOpenTagTasks(bucket.name) }
                                )
                            }
                        }
                    }
                }
            }

            // 3. Contexts Section (expand on click)
            item(key = "sec-contexts-$q") {
                UiBoxSection(
                    title = "Contexts (@)",
                    collapsible = true,
                    initiallyExpanded = q.isNotEmpty() && filteredContexts.isNotEmpty(),
                    headerTrailing = {
                        UiBadge(text = "${filteredContexts.size}")
                    }
                ) {
                    if (filteredContexts.isEmpty()) {
                        Text(
                            text = "No matching @contexts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            filteredContexts.forEach { bucket ->
                                MetadataChipCard(
                                    label = "@${bucket.name}",
                                    bucket = bucket,
                                    onClick = { onOpenContextTasks(bucket.name) }
                                )
                            }
                        }
                    }
                }
            }

            // 4. Custom Views / Spaces Section (expand on click; only custom views here!)
            item(key = "sec-custom-spaces-$q") {
                UiBoxSection(
                    title = "Custom Views",
                    collapsible = true,
                    initiallyExpanded = customSpaces.isNotEmpty(),
                    headerTrailing = {
                        UiBadge(text = "${customSpaces.size}")
                    }
                ) {
                    OutlinedButton(
                        onClick = onNewSpace,
                        shape = RectangleShape,
                        colors = uiOutlinedButtonColors(),
                        border = uiOutlinedButtonBorder(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Custom View")
                    }

                    customSpaces.forEach { space ->
                        val count = remember(state.allTasks, space) {
                            SpaceEvaluator.evaluate(space, state.allTasks).size
                        }
                        val isExpanded = expandedSpaces[space.id] == true
                        val isActive = state.selectedSpaceId == space.slug || state.selectedSpaceId == space.id
                        ExpandableSpaceRow(
                            space = space,
                            count = count,
                            isActive = isActive,
                            isDefault = false,
                            expanded = isExpanded,
                            onToggleExpand = { expandedSpaces[space.id] = !isExpanded },
                            onOpen = { onSelectSpace(space.slug) },
                            onEdit = { onEditSpace(space) },
                            onDelete = { onDeleteSpace(space.slug) }
                        )
                    }
                }
            }

            // 5. Built-in Views (Today, Inbox, Upcoming...) tucked into a collapsed-by-default box so they never clutter!
            if (builtInSpaces.isNotEmpty()) {
                item(key = "sec-builtin-spaces-$q") {
                    UiBoxSection(
                        title = "Built-in Views",
                        collapsible = true,
                        initiallyExpanded = false,
                        headerTrailing = {
                            UiBadge(text = "${builtInSpaces.size}")
                        }
                    ) {
                        builtInSpaces.forEach { space ->
                            val count = remember(state.allTasks, space) {
                                SpaceEvaluator.evaluate(space, state.allTasks).size
                            }
                            val isExpanded = expandedSpaces[space.id] == true
                            val isActive = state.selectedSpaceId == space.slug || state.selectedSpaceId == space.id
                            ExpandableSpaceRow(
                                space = space,
                                count = count,
                                isActive = isActive,
                                isDefault = true,
                                expanded = isExpanded,
                                onToggleExpand = { expandedSpaces[space.id] = !isExpanded },
                                onOpen = { onSelectSpace(space.slug) },
                                onEdit = { onEditSpace(space) },
                                onDelete = null
                            )
                        }
                    }
                }
            }
        }
    }

    settingsProject?.let { bucket ->
        UiProjectSettingsSheet(
            projectName = bucket.name,
            currentColorHex = bucket.colorHex,
            currentIcon = bucket.icon,
            onDismiss = { settingsProject = null },
            onSave = { colorHex, icon -> onSaveProjectSettings(bucket.name, colorHex, icon) }
        )
    }
}

@Composable
private fun ExpandableProjectRow(
    bucket: MetadataBucket,
    previewTasks: List<TaskItem>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenKanban: () -> Unit
) {
    val total = bucket.openCount + bucket.completedCount
    val progress = if (total > 0) bucket.completedCount.toFloat() / total.toFloat() else 0f
    val dotColor = parseHexColor(bucket.colorHex)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(UiTokens.Layer01, RectangleShape)
            .border(
                UiTokens.BorderWidth,
                if (expanded) UiTokens.Interactive else UiTokens.BorderSubtle,
                RectangleShape
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clickable(onClick = onToggleExpand)
        ) {
            Box(
                modifier = Modifier
                    .width(UiTokens.AccentBarWidth)
                    .fillMaxHeight()
                    .background(dotColor)
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    UiProjectIcon(
                        color = dotColor,
                        icon = bucket.icon,
                        boxSize = 18.dp,
                        modifier = Modifier.clickable(onClick = onOpenSettings)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = bucket.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = UiTokens.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Project settings",
                            tint = UiTokens.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (bucket.overdueCount > 0) {
                        UiBadge(
                            text = "${bucket.overdueCount}!",
                            containerColor = UiTokens.ErrorSurface,
                            contentColor = UiTokens.ErrorText,
                            borderColor = UiTokens.SupportError
                        )
                    }
                    UiBadge(
                        text = "${bucket.openCount}",
                        containerColor = UiTokens.Layer02,
                        contentColor = UiTokens.InteractiveOnDark,
                        borderColor = UiTokens.BorderSubtle
                    )
                    IconButton(
                        onClick = onOpenTasks,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Open ${bucket.name} tasks",
                            tint = UiTokens.InteractiveOnDark,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = UiTokens.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (expanded) {
            UiDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(UiTokens.Background, RectangleShape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = UiTokens.Interactive,
                    trackColor = UiTokens.Layer02,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "${bucket.openCount} OPEN",
                        style = UiMonoStyle,
                        color = UiTokens.InteractiveOnDark
                    )
                    Text(
                        text = "${bucket.completedCount} DONE",
                        style = UiMonoStyle,
                        color = UiTokens.TextSecondary
                    )
                    if (bucket.overdueCount > 0) {
                        Text(
                            text = "${bucket.overdueCount} OVERDUE",
                            style = UiMonoStyle,
                            color = UiTokens.ErrorText
                        )
                    }
                }

                if (previewTasks.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        previewTasks.forEach { task ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                UiTaskStatusBox(
                                    status = task.status,
                                    boxSize = 12.dp,
                                    onStatusChange = null
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = task.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = UiTokens.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenTasks,
                        shape = RectangleShape,
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            containerColor = UiTokens.InfoSurface,
                            contentColor = UiTokens.InteractiveOnDark
                        ),
                        border = uiBorderStroke(UiTokens.Interactive),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Text("Open Tasks", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onOpenKanban,
                        shape = RectangleShape,
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            containerColor = UiTokens.Layer01,
                            contentColor = UiTokens.TextPrimary
                        ),
                        border = uiOutlinedButtonBorder(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Icon(Icons.Default.ViewKanban, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Kanban", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandableSpaceRow(
    space: SpaceDefinition,
    count: Int,
    isActive: Boolean,
    isDefault: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isActive) UiTokens.InfoSurface else UiTokens.Layer01, RectangleShape)
            .border(
                UiTokens.BorderWidth,
                if (isActive || expanded) UiTokens.Interactive else UiTokens.BorderSubtle,
                RectangleShape
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = space.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = UiTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                UiBadge(text = "$count")
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onOpen, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open ${space.name}",
                        tint = UiTokens.InteractiveOnDark,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = UiTokens.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (expanded) {
            UiDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(UiTokens.Background, RectangleShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val groupLabel = space.primaryTaskSection?.groupBy ?: "none"
                Text(
                    text = "slug:${space.slug} · group:$groupLabel",
                    style = UiMonoStyle,
                    color = UiTokens.TextSecondary,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit view", tint = UiTokens.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                    if (!isDefault && onDelete != null) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete view", tint = UiTokens.ErrorText, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataChipCard(
    label: String,
    bucket: MetadataBucket,
    onClick: () -> Unit
) {
    Surface(
        shape = RectangleShape,
        color = UiTokens.Layer01,
        modifier = Modifier
            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = UiMonoStyle,
                color = UiTokens.TextPrimary,
                fontWeight = FontWeight.Medium
            )
            UiBadge(
                text = "${bucket.openCount}",
                containerColor = if (bucket.overdueCount > 0) UiTokens.ErrorSurface else UiTokens.Layer02,
                contentColor = if (bucket.overdueCount > 0) UiTokens.ErrorText else UiTokens.InteractiveOnDark,
                borderColor = if (bucket.overdueCount > 0) UiTokens.SupportError else UiTokens.BorderSubtle
            )
        }
    }
}
