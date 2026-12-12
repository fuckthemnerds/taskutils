package dev.taskforge.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewKanban
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.taskforge.core.config.SpaceDefinition
import dev.taskforge.core.config.SpaceEvaluator
import dev.taskforge.core.service.MetadataBucket

private enum class ProjectsSubTab(val label: String) {
    PROJECTS("Projects"),
    VIEWS("Views"),
    METADATA("Tags & @")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectsScreen(
    state: TaskForgeUiState,
    onPickVault: () -> Unit,
    onOpenProjectTasks: (String) -> Unit,
    onOpenProjectKanban: (String) -> Unit,
    onSelectSpace: (String) -> Unit,
    onNewSpace: () -> Unit,
    onEditSpace: (SpaceDefinition) -> Unit,
    onDeleteSpace: (String) -> Unit,
    onOpenTagTasks: (String) -> Unit,
    onOpenContextTasks: (String) -> Unit
) {
    if (!state.hasVaultConnected) {
        VaultConnectPlaceholder(onPickVault = onPickVault)
        return
    }

    var subTab by remember { mutableStateOf(ProjectsSubTab.PROJECTS) }
    var metaSearch by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ProjectsSubTab.entries.forEachIndexed { idx, tab ->
                    SegmentedButton(
                        selected = subTab == tab,
                        onClick = { subTab = tab },
                        shape = SegmentedButtonDefaults.itemShape(idx, ProjectsSubTab.entries.size)
                    ) {
                        Text(tab.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        when (subTab) {
            ProjectsSubTab.PROJECTS -> {
                if (state.projectSummaries.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "No projects found. Add [[Project]] to a task to create one.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.projectSummaries, key = { it.name }) { bucket ->
                            ProjectBucketCard(
                                bucket = bucket,
                                onOpenTasks = { onOpenProjectTasks(bucket.name) },
                                onOpenKanban = { onOpenProjectKanban(bucket.name) }
                            )
                        }
                    }
                }
            }

            ProjectsSubTab.VIEWS -> {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Button(
                            onClick = onNewSpace,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("New Custom View / Space")
                        }
                    }
                    items(state.spaces, key = { it.id }) { space ->
                        val count = remember(state.allTasks, space) {
                            SpaceEvaluator.evaluate(space, state.allTasks).size
                        }
                        val isDefault = space.id.startsWith("default-")
                        val isActive = state.selectedSpaceId == space.slug || state.selectedSpaceId == space.id
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSpace(space.slug) },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surface
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = space.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                text = "$count",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    val groupLabel = space.primaryTaskSection?.groupBy ?: "none"
                                    Text(
                                        text = "Slug: ${space.slug} • Group: $groupLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row {
                                    IconButton(onClick = { onEditSpace(space) }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit view")
                                    }
                                    if (!isDefault) {
                                        IconButton(onClick = { onDeleteSpace(space.slug) }) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Delete view",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ProjectsSubTab.METADATA -> {
                val q = metaSearch.trim()
                val filteredTags = state.tagSummaries.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
                val filteredContexts = state.contextSummaries.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }

                Column(modifier = Modifier.fillMaxSize()) {
                    OutlinedTextField(
                        value = metaSearch,
                        onValueChange = { metaSearch = it },
                        placeholder = { Text("Filter tags or @contexts") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (metaSearch.isNotEmpty()) {
                                IconButton(onClick = { metaSearch = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    )

                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Text(
                                "Tags (${filteredTags.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (filteredTags.isEmpty()) {
                            item {
                                Text(
                                    "No matching tags.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            item {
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

                        item {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Contexts (${filteredContexts.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (filteredContexts.isEmpty()) {
                            item {
                                Text(
                                    "No matching @contexts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            item {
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
                }
            }
        }
    }
}

@Composable
private fun ProjectBucketCard(
    bucket: MetadataBucket,
    onOpenTasks: () -> Unit,
    onOpenKanban: () -> Unit
) {
    val total = bucket.openCount + bucket.completedCount
    val progress = if (total > 0) bucket.completedCount.toFloat() / total.toFloat() else 0f
    val dotColor = parseHexColor(bucket.colorHex)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenTasks),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = bucket.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(onClick = onOpenKanban) {
                    Icon(Icons.Default.ViewKanban, contentDescription = "Open Kanban for ${bucket.name}")
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "${bucket.openCount} open",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${bucket.completedCount} done",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (bucket.overdueCount > 0) {
                    Text(
                        text = "${bucket.overdueCount} overdue",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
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
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${bucket.openCount}",
                style = MaterialTheme.typography.labelSmall,
                color = if (bucket.overdueCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        }
    }
}
