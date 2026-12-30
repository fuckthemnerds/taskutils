package dev.taskutil.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.taskutil.core.config.FilterCondition
import dev.taskutil.core.config.FilterGroup
import dev.taskutil.core.config.FilterGroupSet
import dev.taskutil.core.config.SortCriterion
import dev.taskutil.core.config.SpaceDefinition
import dev.taskutil.core.config.SpaceSection
import dev.taskutil.core.model.ProjectItem
import dev.taskutil.core.model.TaskPriority
import java.util.UUID

private enum class DateWindowPreset(val label: String) {
    ANY("Any"),
    TODAY_AND_OVERDUE("Today & Overdue"),
    OVERDUE("Overdue Only"),
    NEXT_7("Next 7 Days"),
    NEXT_14("Next 14 Days"),
    NO_DATE("No Date (Inbox)")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpaceEditorSheet(
    existingSpace: SpaceDefinition?,
    projects: List<ProjectItem>,
    onDismiss: () -> Unit,
    onSave: (SpaceDefinition) -> Unit
) {
    val existingSection = existingSpace?.primaryTaskSection
    val existingConditions = existingSection?.query?.filterGroups?.flatMap { it.conditions }.orEmpty()

    var name by remember(existingSpace?.id) { mutableStateOf(existingSpace?.name.orEmpty()) }
    var groupBy by remember(existingSpace?.id) { mutableStateOf(existingSection?.groupBy ?: "happensDate") }
    var sortField by remember(existingSpace?.id) {
        mutableStateOf(existingSection?.sortCriteria?.firstOrNull()?.field ?: "dueDate")
    }
    var onlyOpen by remember(existingSpace?.id) {
        mutableStateOf(
            existingSpace == null || existingConditions.any {
                it.type == "status" && it.operator == "not_equals" && it.value?.contains("done", true) == true
            }
        )
    }
    var datePreset by remember(existingSpace?.id) {
        val detected = when {
            existingConditions.any { it.type == "due_date" && it.operator == "is_overdue" } -> DateWindowPreset.OVERDUE
            existingConditions.any { it.type == "due_date" && it.operator == "today" } -> DateWindowPreset.TODAY_AND_OVERDUE
            existingConditions.any { it.type == "due_date" && it.operator == "in_next_days" && it.days == 7 } -> DateWindowPreset.NEXT_7
            existingConditions.any { it.type == "due_date" && it.operator == "in_next_days" && it.days == 14 } -> DateWindowPreset.NEXT_14
            existingConditions.any { it.type == "due_date" && it.operator == "is_null" } -> DateWindowPreset.NO_DATE
            else -> DateWindowPreset.ANY
        }
        mutableStateOf(detected)
    }
    var priorityFilter by remember(existingSpace?.id) {
        val cond = existingConditions.firstOrNull { it.type == "priority" && it.operator == "equals" }
        mutableStateOf(cond?.value?.let { TaskPriority.fromStringOrNull(it) })
    }
    var tagFilter by remember(existingSpace?.id) {
        mutableStateOf(existingConditions.firstOrNull { it.type == "tag" && it.operator == "contains" }?.value.orEmpty())
    }
    var projectFilter by remember(existingSpace?.id) {
        mutableStateOf(existingConditions.firstOrNull { it.type == "project" && it.operator == "contains" }?.value.orEmpty())
    }
    var defaultTagsText by remember(existingSpace?.id) {
        mutableStateOf(existingSpace?.defaultTags?.joinToString(", ").orEmpty())
    }
    var defaultProject by remember(existingSpace?.id) {
        mutableStateOf(existingSpace?.defaultProjects?.firstOrNull().orEmpty())
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RectangleShape,
        containerColor = UiTokens.Layer01,
        contentColor = UiTokens.TextPrimary,
        dragHandle = { UiModalDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = (if (existingSpace == null) "NEW CUSTOM VIEW / SPACE" else "EDIT ${existingSpace.name}").uppercase(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                color = UiTokens.TextPrimary
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("View Name") },
                singleLine = true,
                shape = RectangleShape,
                colors = uiTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            val groupOptions = remember {
                listOf(
                    "none" to "None",
                    "happensDate" to "Date",
                    "priority" to "Priority",
                    "project" to "Project",
                    "status" to "Status",
                    "tag" to "Tag"
                )
            }
            val sortOptions = remember {
                listOf(
                    "dueDate" to "Due Date",
                    "priority" to "Priority",
                    "dateCreated" to "Created",
                    "alphabetical" to "Title"
                )
            }

            UiBoxSection(title = "Display") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val currentGroupLabel = groupOptions.firstOrNull { it.first.equals(groupBy, ignoreCase = true) }?.second ?: groupBy
                    UiDropdownPill(
                        label = "Group By",
                        value = currentGroupLabel,
                        isActive = !groupBy.equals("none", ignoreCase = true)
                    ) { dismiss ->
                        groupOptions.forEach { (key, label) ->
                            UiDropdownMenuItem(
                                text = label,
                                selected = groupBy.equals(key, ignoreCase = true)
                            ) {
                                groupBy = key; dismiss()
                            }
                        }
                    }

                    val currentSortLabel = sortOptions.firstOrNull { it.first.equals(sortField, ignoreCase = true) }?.second ?: sortField
                    UiDropdownPill(
                        label = "Sort By",
                        value = currentSortLabel
                    ) { dismiss ->
                        sortOptions.forEach { (key, label) ->
                            UiDropdownMenuItem(
                                text = label,
                                selected = sortField.equals(key, ignoreCase = true)
                            ) {
                                sortField = key; dismiss()
                            }
                        }
                    }
                }
            }

            UiBoxSection(title = "Filters") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UiDropdownPill(
                        label = "Status",
                        value = if (onlyOpen) "Open Tasks Only" else "Include Done & Cancelled",
                        isActive = onlyOpen
                    ) { dismiss ->
                        UiDropdownMenuItem(
                            text = "Open Tasks Only",
                            selected = onlyOpen
                        ) {
                            onlyOpen = true; dismiss()
                        }
                        UiDropdownMenuItem(
                            text = "Include Done & Cancelled",
                            selected = !onlyOpen
                        ) {
                            onlyOpen = false; dismiss()
                        }
                    }

                    UiDropdownPill(
                        label = "Date Window",
                        value = datePreset.label,
                        isActive = datePreset != DateWindowPreset.ANY
                    ) { dismiss ->
                        DateWindowPreset.entries.forEach { preset ->
                            UiDropdownMenuItem(
                                text = preset.label,
                                selected = datePreset == preset
                            ) {
                                datePreset = preset; dismiss()
                            }
                        }
                    }

                    UiDropdownPill(
                        label = "Priority",
                        value = priorityFilter?.displayName ?: "Any",
                        isActive = priorityFilter != null
                    ) { dismiss ->
                        UiDropdownMenuItem(
                            text = "Any",
                            selected = priorityFilter == null
                        ) {
                            priorityFilter = null; dismiss()
                        }
                        listOf(TaskPriority.HIGHEST, TaskPriority.HIGH, TaskPriority.MEDIUM, TaskPriority.LOW).forEach { p ->
                            UiDropdownMenuItem(
                                text = p.displayName,
                                selected = priorityFilter == p,
                                leadingContent = { UiPriorityIcon(priority = p) }
                            ) {
                                priorityFilter = p; dismiss()
                            }
                        }
                    }

                    if (projects.isNotEmpty()) {
                        UiProjectDropdownPill(
                            selectedProject = projectFilter.ifBlank { null },
                            projects = projects,
                            allowClear = true,
                            emptyLabel = "Any",
                            onSelect = { projectFilter = it.orEmpty() }
                        )
                    }
                }

                OutlinedTextField(
                    value = tagFilter,
                    onValueChange = { tagFilter = it },
                    label = { Text("Filter by #tag (optional)") },
                    singleLine = true,
                    shape = RectangleShape,
                    colors = uiTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            UiBoxSection(title = "Quick Add Defaults") {
                OutlinedTextField(
                    value = defaultTagsText,
                    onValueChange = { defaultTagsText = it },
                    label = { Text("Quick Add default tags (comma-separated)") },
                    singleLine = true,
                    shape = RectangleShape,
                    colors = uiTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = defaultProject,
                    onValueChange = { defaultProject = it },
                    label = { Text("Quick Add default project (optional)") },
                    singleLine = true,
                    shape = RectangleShape,
                    colors = uiTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RectangleShape,
                    colors = uiOutlinedButtonColors(),
                    border = uiOutlinedButtonBorder(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    enabled = name.isNotBlank(),
                    shape = RectangleShape,
                    colors = uiPrimaryButtonColors(),
                    onClick = {
                        val cleanName = name.trim()
                        val slug = existingSpace?.slug ?: cleanName.lowercase()
                            .replace(Regex("[^a-z0-9]+"), "-")
                            .trim('-')
                            .ifEmpty { "view-${System.currentTimeMillis() % 10000}" }
                        val groups = mutableListOf<FilterGroup>()
                        if (onlyOpen) {
                            groups.add(
                                FilterGroup(
                                    id = "open-status",
                                    matchMode = "all",
                                    conditions = listOf(
                                        FilterCondition(type = "status", operator = "not_equals", value = "TaskStatus.done"),
                                        FilterCondition(type = "status", operator = "not_equals", value = "TaskStatus.cancelled")
                                    )
                                )
                            )
                        }
                        when (datePreset) {
                            DateWindowPreset.ANY -> Unit
                            DateWindowPreset.TODAY_AND_OVERDUE -> groups.add(
                                FilterGroup(
                                    id = "date-today",
                                    matchMode = "any",
                                    conditions = listOf(
                                        FilterCondition(type = "due_date", operator = "today"),
                                        FilterCondition(type = "due_date", operator = "before_today"),
                                        FilterCondition(type = "scheduled_date", operator = "today"),
                                        FilterCondition(type = "scheduled_date", operator = "before_today")
                                    )
                                )
                            )
                            DateWindowPreset.OVERDUE -> groups.add(
                                FilterGroup(
                                    id = "date-overdue",
                                    conditions = listOf(FilterCondition(type = "due_date", operator = "is_overdue"))
                                )
                            )
                            DateWindowPreset.NEXT_7 -> groups.add(
                                FilterGroup(
                                    id = "date-next7",
                                    matchMode = "any",
                                    conditions = listOf(
                                        FilterCondition(type = "due_date", operator = "in_next_days", days = 7),
                                        FilterCondition(type = "scheduled_date", operator = "in_next_days", days = 7)
                                    )
                                )
                            )
                            DateWindowPreset.NEXT_14 -> groups.add(
                                FilterGroup(
                                    id = "date-next14",
                                    matchMode = "any",
                                    conditions = listOf(
                                        FilterCondition(type = "due_date", operator = "in_next_days", days = 14),
                                        FilterCondition(type = "scheduled_date", operator = "in_next_days", days = 14)
                                    )
                                )
                            )
                            DateWindowPreset.NO_DATE -> groups.add(
                                FilterGroup(
                                    id = "date-none",
                                    matchMode = "all",
                                    conditions = listOf(
                                        FilterCondition(type = "due_date", operator = "is_null"),
                                        FilterCondition(type = "scheduled_date", operator = "is_null"),
                                        FilterCondition(type = "start_date", operator = "is_null")
                                    )
                                )
                            )
                        }
                        priorityFilter?.let { p ->
                            groups.add(
                                FilterGroup(
                                    id = "prio",
                                    conditions = listOf(
                                        FilterCondition(type = "priority", operator = "equals", value = "TaskPriority.${p.yamlValue}")
                                    )
                                )
                            )
                        }
                        if (tagFilter.isNotBlank()) {
                            groups.add(
                                FilterGroup(
                                    id = "tag",
                                    conditions = listOf(
                                        FilterCondition(type = "tag", operator = "contains", value = tagFilter.trim().removePrefix("#"))
                                    )
                                )
                            )
                        }
                        if (projectFilter.isNotBlank()) {
                            groups.add(
                                FilterGroup(
                                    id = "project",
                                    conditions = listOf(
                                        FilterCondition(type = "project", operator = "contains", value = projectFilter.trim())
                                    )
                                )
                            )
                        }

                        val defTags = defaultTagsText.split(',')
                            .map { it.trim().removePrefix("#") }
                            .filter { it.isNotEmpty() }
                        val defProjs = listOfNotNull(defaultProject.trim().takeIf { it.isNotEmpty() })

                        val space = (existingSpace ?: SpaceDefinition(
                            id = "custom-${UUID.randomUUID().toString().take(8)}",
                            slug = slug,
                            name = cleanName
                        )).copy(
                            name = cleanName,
                            modifiedAt = System.currentTimeMillis(),
                            defaultTags = defTags,
                            defaultProjects = defProjs,
                            sections = listOf(
                                SpaceSection(
                                    id = "primary",
                                    kind = "taskQuery",
                                    groupBy = groupBy,
                                    query = FilterGroupSet(filterGroups = groups, filterGroupsMatchMode = "all"),
                                    sortCriteria = listOf(
                                        SortCriterion(sortField, ascending = sortField != "priority" && sortField != "dateCreated")
                                    )
                                )
                            )
                        )
                        onSave(space)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save View")
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}
