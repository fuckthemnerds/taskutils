package dev.taskutil.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.taskutil.android.calendar.CalendarSyncManager
import dev.taskutil.android.storage.AppPreferencesState
import dev.taskutil.android.util.ExternalAppLauncher
import dev.taskutil.core.config.CustomPropertyDef
import dev.taskutil.core.model.OnCompletionAction
import dev.taskutil.core.model.ProjectItem
import dev.taskutil.core.model.RecurrenceRule
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskMutation
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskStatus
import dev.taskutil.core.service.MetadataBucket
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

private enum class ActiveDateField { DUE, SCHEDULED, START, REMINDER }
private enum class ActiveTimeField { DUE, SCHEDULED, REMINDER }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditorSheet(
    task: TaskItem,
    allTasks: List<TaskItem>,
    projects: List<ProjectItem>,
    projectSummaries: List<MetadataBucket> = emptyList(),
    tagSummaries: List<MetadataBucket> = emptyList(),
    contextSummaries: List<MetadataBucket> = emptyList(),
    customProperties: List<CustomPropertyDef>,
    preferences: AppPreferencesState,
    onDismiss: () -> Unit,
    onSave: (String, TaskMutation) -> Unit,
    onArchive: (String) -> Unit,
    onDelete: (String) -> Unit,
    onConvertFormat: (String) -> Unit,
    onAddSubtask: (TaskItem, String) -> Unit,
    onUpdateSubtaskStatus: (TaskItem, TaskStatus) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(task.id) { mutableStateOf(task.title) }
    var status by remember(task.id) { mutableStateOf(task.status) }
    var priority by remember(task.id) { mutableStateOf(task.priority) }
    var project by remember(task.id) { mutableStateOf(task.project.orEmpty()) }
    var dueDate by remember(task.id) { mutableStateOf(task.dueDate.orEmpty()) }
    var dueTime by remember(task.id) { mutableStateOf(task.dueTime.orEmpty()) }
    var scheduledDate by remember(task.id) { mutableStateOf(task.scheduledDate.orEmpty()) }
    var scheduledTime by remember(task.id) { mutableStateOf(task.scheduledTime.orEmpty()) }
    var startDate by remember(task.id) { mutableStateOf(task.startDate.orEmpty()) }
    var reminderAt by remember(task.id) { mutableStateOf(task.reminderAt.orEmpty()) }
    var durationText by remember(task.id) { mutableStateOf(task.durationMinutes?.toString().orEmpty()) }
    var onCompletion by remember(task.id) { mutableStateOf(task.onCompletion) }
    var tagsText by remember(task.id) { mutableStateOf(task.tags.joinToString(", ")) }
    var contextsText by remember(task.id) { mutableStateOf(task.contexts.joinToString(", ")) }
    var dependsOn by remember(task.id) { mutableStateOf(task.dependsOn) }
    var recurrenceText by remember(task.id) { mutableStateOf(task.recurrence?.toRRule().orEmpty()) }
    var description by remember(task.id) { mutableStateOf(task.description.orEmpty()) }
    var newLogEntry by remember(task.id) { mutableStateOf("") }
    var newSubtaskTitle by remember(task.id) { mutableStateOf("") }

    val propValues = remember(task.id) {
        mutableStateMapOf<String, String>().apply {
            customProperties.forEach { def ->
                val raw = task.props[def.key]
                put(def.key, (raw as? JsonPrimitive)?.content ?: raw?.toString().orEmpty())
            }
            task.props.forEach { (k, v) ->
                if (!containsKey(k)) {
                    put(k, (v as? JsonPrimitive)?.content ?: v.toString())
                }
            }
        }
    }
    var newPropKey by remember { mutableStateOf("") }
    var newPropVal by remember { mutableStateOf("") }

    var activeDateField by remember { mutableStateOf<ActiveDateField?>(null) }
    var activeTimeField by remember { mutableStateOf<ActiveTimeField?>(null) }
    var showDepsDialog by remember { mutableStateOf(false) }
    var showDescriptionEditor by remember(task.id) { mutableStateOf(!task.description.isNullOrBlank()) }

    val subtasks = remember(allTasks, task.id) {
        allTasks.filter {
            (it.parent != null && it.parent.equals(task.title, ignoreCase = true)) ||
                (task.stableId != null && it.parentId == task.stableId)
        }
    }

    val currentTagsSet = remember(tagsText) {
        tagsText.split(',').map { it.trim().removePrefix("#").lowercase() }.filter { it.isNotEmpty() }.toSet()
    }
    val suggestedTags = remember(tagSummaries, currentTagsSet) {
        tagSummaries
            .filter { it.name.lowercase() !in currentTagsSet }
            .sortedWith(
                compareByDescending<MetadataBucket> { it.openCount + it.completedCount }
                    .thenBy { it.name.lowercase() }
            )
            .take(10)
    }

    val currentContextsSet = remember(contextsText) {
        contextsText.split(',').map { it.trim().removePrefix("@").lowercase() }.filter { it.isNotEmpty() }.toSet()
    }
    val suggestedContexts = remember(contextSummaries, currentContextsSet) {
        contextSummaries
            .filter { it.name.lowercase() !in currentContextsSet }
            .sortedWith(
                compareByDescending<MetadataBucket> { it.openCount + it.completedCount }
                    .thenBy { it.name.lowercase() }
            )
            .take(10)
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (task.isYaml) "EDIT TASK FILE" else "EDIT INLINE TASK",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    color = UiTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(UiTokens.Layer02, RectangleShape)
                            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                            .clickable { onArchive(task.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Inventory2,
                            contentDescription = "Archive task",
                            tint = UiTokens.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(UiTokens.ErrorSurface, RectangleShape)
                            .border(UiTokens.BorderWidth, UiTokens.SupportError, RectangleShape)
                            .clickable { onDelete(task.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete task",
                            tint = UiTokens.ErrorText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = task.source.relativePath,
                style = UiMonoStyle,
                color = UiTokens.TextSecondary
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                shape = RectangleShape,
                colors = uiTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            // Expand-on-click inline Description (for YamlNotes)
            if (task.isYaml) {
                if (showDescriptionEditor || description.isNotBlank()) {
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description") },
                        trailingIcon = {
                            if (description.isEmpty()) {
                                IconButton(
                                    onClick = { showDescriptionEditor = false },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Collapse description", modifier = Modifier.size(14.dp))
                                }
                            }
                        },
                        minLines = 2,
                        maxLines = 5,
                        shape = RectangleShape,
                        colors = uiTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UiTokens.Background, RectangleShape)
                            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                            .clickable { showDescriptionEditor = true }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = UiTokens.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Add description",
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    }
                }
            }

            // Compact TaskUtil-style Property Pills ("+ To Do" when default, chosen value when changed)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UiQuickPropertyPill(
                    defaultLabel = "To Do",
                    activeValue = status.displayName,
                    isDefault = status == TaskStatus.TODO,
                    leadingContent = {
                        UiTaskStatusBox(status = status, boxSize = 14.dp, onStatusChange = null)
                    }
                ) { dismiss ->
                    TaskStatus.entries.forEach { s ->
                        UiDropdownMenuItem(
                            text = s.displayName,
                            selected = status == s,
                            leadingContent = {
                                UiTaskStatusBox(status = s, boxSize = 16.dp, onStatusChange = null)
                            }
                        ) {
                            status = s; dismiss()
                        }
                    }
                }

                UiQuickPropertyPill(
                    defaultLabel = "Priority",
                    activeValue = priority.displayName,
                    isDefault = priority == TaskPriority.NONE,
                    leadingContent = {
                        UiPriorityIcon(priority = priority)
                    }
                ) { dismiss ->
                    TaskPriority.entries.forEach { p ->
                        UiDropdownMenuItem(
                            text = p.displayName,
                            selected = priority == p,
                            leadingContent = {
                                UiPriorityIcon(priority = p)
                            }
                        ) {
                            priority = p; dismiss()
                        }
                    }
                }

                UiProjectDropdownPill(
                    selectedProject = project.ifBlank { null },
                    projects = projects,
                    projectSummaries = projectSummaries,
                    allowClear = true,
                    label = "Project",
                    compactDefault = true,
                    onSelect = { project = it.orEmpty() }
                )

                UiQuickPropertyPill(
                    defaultLabel = "On Complete",
                    activeValue = "On Done: ${onCompletion.yamlValue.replaceFirstChar { it.uppercase() }}",
                    isDefault = onCompletion == OnCompletionAction.KEEP
                ) { dismiss ->
                    OnCompletionAction.entries.forEach { act ->
                        UiDropdownMenuItem(
                            text = act.yamlValue.replaceFirstChar { it.uppercase() },
                            selected = onCompletion == act
                        ) {
                            onCompletion = act; dismiss()
                        }
                    }
                }
            }

            // Expand-on-click Schedule & Repeat Box
            val scheduleSummary = remember(dueDate, dueTime, scheduledDate, durationText, recurrenceText) {
                buildList {
                    if (dueDate.isNotBlank()) add("Due $dueDate${if (dueTime.isNotBlank()) " $dueTime" else ""}")
                    else if (scheduledDate.isNotBlank()) add("~$scheduledDate")
                    if (durationText.isNotBlank()) add("${durationText}m")
                    if (recurrenceText.isNotBlank()) add("Repeat")
                }.joinToString(" · ")
            }
            UiBoxSection(
                title = "Schedule & Repeat",
                collapsible = true,
                initiallyExpanded = false,
                headerTrailing = {
                    if (scheduleSummary.isNotEmpty()) {
                        UiBadge(
                            text = scheduleSummary,
                            containerColor = UiTokens.InfoSurface,
                            contentColor = UiTokens.InteractiveOnDark,
                            borderColor = UiTokens.Interactive
                        )
                    }
                }
            ) {
                DateTimePickerRow(
                    label = "Due",
                    dateValue = dueDate,
                    timeValue = dueTime,
                    onPickDate = { activeDateField = ActiveDateField.DUE },
                    onPickTime = { activeTimeField = ActiveTimeField.DUE },
                    onClear = {
                        dueDate = ""
                        dueTime = ""
                    }
                )
                DateTimePickerRow(
                    label = "Scheduled",
                    dateValue = scheduledDate,
                    timeValue = scheduledTime,
                    onPickDate = { activeDateField = ActiveDateField.SCHEDULED },
                    onPickTime = { activeTimeField = ActiveTimeField.SCHEDULED },
                    onClear = {
                        scheduledDate = ""
                        scheduledTime = ""
                    }
                )
                DateTimePickerRow(
                    label = "Start",
                    dateValue = startDate,
                    timeValue = null,
                    onPickDate = { activeDateField = ActiveDateField.START },
                    onPickTime = null,
                    onClear = { startDate = "" }
                )
                DateTimePickerRow(
                    label = "Reminder",
                    dateValue = reminderAt.substringBefore('T', "").takeIf { reminderAt.isNotBlank() }.orEmpty(),
                    timeValue = reminderAt.substringAfter('T', "").takeIf { reminderAt.contains('T') },
                    onPickDate = { activeDateField = ActiveDateField.REMINDER },
                    onPickTime = { activeTimeField = ActiveTimeField.REMINDER },
                    onClear = { reminderAt = "" }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = durationText,
                        onValueChange = { durationText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Duration (min)") },
                        singleLine = true,
                        shape = RectangleShape,
                        colors = uiTextFieldColors(),
                        modifier = Modifier.weight(0.9f)
                    )
                    OutlinedTextField(
                        value = recurrenceText,
                        onValueChange = { recurrenceText = it },
                        label = { Text("Recurrence") },
                        singleLine = true,
                        shape = RectangleShape,
                        colors = uiTextFieldColors(),
                        modifier = Modifier.weight(1.3f)
                    )
                }

                UiQuickPropertyPill(
                    defaultLabel = "Repeat Preset",
                    activeValue = recurrenceText,
                    isDefault = recurrenceText.isBlank(),
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Repeat,
                            contentDescription = null,
                            tint = UiTokens.InteractiveOnDark,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                ) { dismiss ->
                    listOf(
                        "" to "None",
                        "FREQ=DAILY" to "Daily",
                        "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR" to "Weekdays",
                        "FREQ=WEEKLY" to "Weekly",
                        "FREQ=MONTHLY" to "Monthly",
                        "FREQ=YEARLY" to "Yearly"
                    ).forEach { (rrule, label) ->
                        UiDropdownMenuItem(
                            text = label,
                            selected = recurrenceText.equals(rrule, ignoreCase = true)
                        ) {
                            recurrenceText = rrule; dismiss()
                        }
                    }
                }
            }

            // Expand-on-click Organize Box (Tags & @Contexts with clickable usage-sorted suggestion pills)
            val organizeSummary = remember(currentTagsSet, currentContextsSet) {
                buildList {
                    if (currentTagsSet.isNotEmpty()) add("${currentTagsSet.size} tags")
                    if (currentContextsSet.isNotEmpty()) add("${currentContextsSet.size} @")
                }.joinToString(" · ")
            }
            UiBoxSection(
                title = "Tags & @Contexts",
                collapsible = true,
                initiallyExpanded = false,
                headerTrailing = {
                    if (organizeSummary.isNotEmpty()) {
                        UiBadge(text = organizeSummary)
                    }
                }
            ) {
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (comma)") },
                    singleLine = true,
                    shape = RectangleShape,
                    colors = uiTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (suggestedTags.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(suggestedTags, key = { it.name }) { bucket ->
                            val count = bucket.openCount + bucket.completedCount
                            Row(
                                modifier = Modifier
                                    .background(UiTokens.Layer01, RectangleShape)
                                    .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                                    .clickable {
                                        val existing = tagsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                        tagsText = (existing + bucket.name).joinToString(", ")
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "+ #${bucket.name}",
                                    style = UiMonoStyle,
                                    color = UiTokens.InteractiveOnDark
                                )
                                if (count > 0) {
                                    Text(
                                        text = count.toString(),
                                        style = UiMonoStyle,
                                        color = UiTokens.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = contextsText,
                    onValueChange = { contextsText = it },
                    label = { Text("@Contexts (comma)") },
                    singleLine = true,
                    shape = RectangleShape,
                    colors = uiTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (suggestedContexts.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(suggestedContexts, key = { it.name }) { bucket ->
                            val count = bucket.openCount + bucket.completedCount
                            Row(
                                modifier = Modifier
                                    .background(UiTokens.Layer01, RectangleShape)
                                    .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                                    .clickable {
                                        val existing = contextsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                        contextsText = (existing + bucket.name).joinToString(", ")
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "+ @${bucket.name}",
                                    style = UiMonoStyle,
                                    color = UiTokens.InfoText
                                )
                                if (count > 0) {
                                    Text(
                                        text = count.toString(),
                                        style = UiMonoStyle,
                                        color = UiTokens.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Expand-on-click Subtasks & Dependencies Box
            UiBoxSection(
                title = "Subtasks & Dependencies",
                collapsible = true,
                initiallyExpanded = subtasks.isNotEmpty(),
                headerTrailing = {
                    UiBadge(text = "${subtasks.size} sub · ${dependsOn.size} deps")
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Blocked by (${dependsOn.size})",
                        style = MaterialTheme.typography.bodySmall,
                        color = UiTokens.TextSecondary
                    )
                    TextButton(onClick = { showDepsDialog = true }) {
                        Text("Pick Blockers", color = UiTokens.InteractiveOnDark)
                    }
                }

                subtasks.forEach { child ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        UiTaskStatusBox(
                            status = child.status,
                            boxSize = 16.dp,
                            touchTargetSize = 28.dp,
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newSubtaskTitle,
                        onValueChange = { newSubtaskTitle = it },
                        label = { Text("Add subtask") },
                        singleLine = true,
                        shape = RectangleShape,
                        colors = uiTextFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (newSubtaskTitle.isNotBlank()) {
                                onAddSubtask(task, newSubtaskTitle)
                                newSubtaskTitle = ""
                            }
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add subtask", tint = UiTokens.InteractiveOnDark)
                    }
                }
            }

            // Collapsible Custom Properties & External Actions Box
            val nonEmptyPropsCount = propValues.values.count { it.isNotBlank() }
            UiBoxSection(
                title = "Custom Properties & Actions",
                collapsible = true,
                initiallyExpanded = false,
                headerTrailing = {
                    if (nonEmptyPropsCount > 0) {
                        UiBadge(text = "$nonEmptyPropsCount props")
                    }
                }
            ) {
                if (task.isYaml && task.source.relativePath.startsWith("Legacy/")) {
                    OutlinedTextField(
                        value = newLogEntry,
                        onValueChange = { newLogEntry = it },
                        label = { Text("Append to Legacy Details-Logbuch") },
                        maxLines = 2,
                        shape = RectangleShape,
                        colors = uiTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (propValues.isNotEmpty() || customProperties.isNotEmpty()) {
                    UiSectionEyebrow("Custom Properties")
                    propValues.keys.sorted().forEach { key ->
                        OutlinedTextField(
                            value = propValues[key].orEmpty(),
                            onValueChange = { propValues[key] = it },
                            label = { Text(key) },
                            singleLine = true,
                            shape = RectangleShape,
                            colors = uiTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newPropKey,
                        onValueChange = { newPropKey = it },
                        label = { Text("Prop key") },
                        singleLine = true,
                        shape = RectangleShape,
                        colors = uiTextFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = newPropVal,
                        onValueChange = { newPropVal = it },
                        label = { Text("Value") },
                        singleLine = true,
                        shape = RectangleShape,
                        colors = uiTextFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (newPropKey.isNotBlank()) {
                                propValues[newPropKey.trim()] = newPropVal.trim()
                                newPropKey = ""
                                newPropVal = ""
                            }
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add property", tint = UiTokens.InteractiveOnDark)
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        shape = RectangleShape,
                        colors = uiOutlinedButtonColors(),
                        border = uiOutlinedButtonBorder(),
                        onClick = {
                            if (!ExternalAppLauncher.openInEditor(context, preferences, task.source.relativePath)) {
                                onShowMessage("Vault editor app is not installed")
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Editor")
                    }
                    OutlinedButton(
                        shape = RectangleShape,
                        colors = uiOutlinedButtonColors(),
                        border = uiOutlinedButtonBorder(),
                        onClick = {
                            if (!CalendarSyncManager.openTaskInCalendar(context, task)) {
                                onShowMessage("No calendar app available")
                            }
                        }
                    ) {
                        Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Device calendar")
                    }
                    OutlinedButton(
                        shape = RectangleShape,
                        colors = uiOutlinedButtonColors(),
                        border = uiOutlinedButtonBorder(),
                        onClick = { onConvertFormat(task.id) }
                    ) {
                        Text(if (task.isYaml) "Convert to Inline" else "Convert to TaskNote")
                    }
                }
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
                    shape = RectangleShape,
                    colors = uiPrimaryButtonColors(),
                    onClick = {
                        val parsedTags = tagsText.split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }
                        val parsedContexts = contextsText.split(',').map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() }
                        val parsedDur = durationText.toIntOrNull()
                        val setPropsMap = linkedMapOf<String, JsonElement>()
                        val clearPropsList = mutableListOf<String>()
                        propValues.forEach { (k, v) ->
                            val clean = v.trim()
                            if (clean.isEmpty()) {
                                if (task.props.containsKey(k)) clearPropsList.add(k)
                            } else {
                                setPropsMap[k] = JsonPrimitive(clean)
                            }
                        }
                        val mutation = TaskMutation(
                            title = title.trim().takeIf { it.isNotEmpty() },
                            status = status,
                            priority = priority,
                            dueDate = dueDate.trim().takeIf { it.isNotEmpty() },
                            clearDueDate = dueDate.isBlank() && task.dueDate != null,
                            dueTime = dueTime.trim().takeIf { it.isNotEmpty() },
                            clearDueTime = dueTime.isBlank() && task.dueTime != null,
                            scheduledDate = scheduledDate.trim().takeIf { it.isNotEmpty() },
                            clearScheduledDate = scheduledDate.isBlank() && task.scheduledDate != null,
                            scheduledTime = scheduledTime.trim().takeIf { it.isNotEmpty() },
                            clearScheduledTime = scheduledTime.isBlank() && task.scheduledTime != null,
                            startDate = startDate.trim().takeIf { it.isNotEmpty() },
                            clearStartDate = startDate.isBlank() && task.startDate != null,
                            project = project.trim().takeIf { it.isNotEmpty() },
                            clearProject = project.isBlank() && task.project != null,
                            tags = parsedTags,
                            contexts = parsedContexts,
                            dependsOn = dependsOn,
                            onCompletion = onCompletion,
                            durationMinutes = parsedDur,
                            clearDuration = parsedDur == null && task.durationMinutes != null,
                            reminderAt = reminderAt.trim().takeIf { it.isNotEmpty() },
                            clearReminderAt = reminderAt.isBlank() && task.reminderAt != null,
                            recurrence = RecurrenceRule.parse(recurrenceText),
                            clearRecurrence = recurrenceText.isBlank() && task.recurrence != null,
                            description = if (task.isYaml) description.trim() else null,
                            clearDescription = task.isYaml && description.isBlank() && !task.description.isNullOrBlank(),
                            appendLogEntry = newLogEntry.trim().takeIf { it.isNotEmpty() },
                            setProps = setPropsMap,
                            clearProps = clearPropsList
                        )
                        onSave(task.id, mutation)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save Changes")
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    activeDateField?.let { field ->
        val init = when (field) {
            ActiveDateField.DUE -> dueDate
            ActiveDateField.SCHEDULED -> scheduledDate
            ActiveDateField.START -> startDate
            ActiveDateField.REMINDER -> reminderAt.substringBefore('T', "")
        }
        TaskDatePickerDialog(
            initialDate = init,
            onDismiss = { activeDateField = null },
            onConfirm = { picked ->
                when (field) {
                    ActiveDateField.DUE -> dueDate = picked
                    ActiveDateField.SCHEDULED -> scheduledDate = picked
                    ActiveDateField.START -> startDate = picked
                    ActiveDateField.REMINDER -> {
                        val existingTime = reminderAt.substringAfter('T', "").takeIf { reminderAt.contains('T') && it.isNotBlank() }
                            ?: defaultUpcomingTimeForDate(picked)
                        reminderAt = "${picked}T$existingTime"
                    }
                }
                activeDateField = null
            },
            onClear = {
                when (field) {
                    ActiveDateField.DUE -> { dueDate = ""; dueTime = "" }
                    ActiveDateField.SCHEDULED -> { scheduledDate = ""; scheduledTime = "" }
                    ActiveDateField.START -> startDate = ""
                    ActiveDateField.REMINDER -> reminderAt = ""
                }
                activeDateField = null
            }
        )
    }

    activeTimeField?.let { field ->
        val init = when (field) {
            ActiveTimeField.DUE -> dueTime
            ActiveTimeField.SCHEDULED -> scheduledTime
            ActiveTimeField.REMINDER -> reminderAt.substringAfter('T', "").takeIf { reminderAt.contains('T') && it.isNotBlank() }.orEmpty()
        }
        TaskTimePickerDialog(
            initialTime = init,
            onDismiss = { activeTimeField = null },
            onConfirm = { picked ->
                when (field) {
                    ActiveTimeField.DUE -> {
                        dueTime = picked
                        if (dueDate.isBlank()) dueDate = java.time.LocalDate.now().toString()
                    }
                    ActiveTimeField.SCHEDULED -> {
                        scheduledTime = picked
                        if (scheduledDate.isBlank()) scheduledDate = java.time.LocalDate.now().toString()
                    }
                    ActiveTimeField.REMINDER -> {
                        val today = java.time.LocalDate.now()
                        val todayStr = today.toString()
                        val existingRemDate = reminderAt.substringBefore('T', "").takeIf { reminderAt.isNotBlank() }
                        val pickedTime = runCatching { java.time.LocalTime.parse(picked) }.getOrNull()
                        val baseDate = when {
                            existingRemDate != null -> existingRemDate
                            dueDate.isNotBlank() && dueDate >= todayStr -> dueDate
                            scheduledDate.isNotBlank() && scheduledDate >= todayStr -> scheduledDate
                            pickedTime != null && pickedTime.isBefore(java.time.LocalTime.now().minusMinutes(1)) ->
                                today.plusDays(1).toString()
                            else -> todayStr
                        }
                        reminderAt = "${baseDate}T$picked"
                    }
                }
                activeTimeField = null
            },
            onClear = {
                when (field) {
                    ActiveTimeField.DUE -> dueTime = ""
                    ActiveTimeField.SCHEDULED -> scheduledTime = ""
                    ActiveTimeField.REMINDER -> reminderAt = ""
                }
                activeTimeField = null
            }
        )
    }

    if (showDepsDialog) {
        val candidates = remember(allTasks, task.id) {
            allTasks.filter { it.id != task.id && !it.status.isTerminal }
        }
        AlertDialog(
            onDismissRequest = { showDepsDialog = false },
            shape = RectangleShape,
            containerColor = UiTokens.Layer01,
            titleContentColor = UiTokens.TextPrimary,
            textContentColor = UiTokens.TextPrimary,
            title = { Text("Blocked By Tasks") },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    items(candidates, key = { it.id }) { candidate ->
                        val ref = candidate.stableId ?: candidate.id
                        val checked = ref in dependsOn || candidate.title in dependsOn
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    dependsOn = if (checked) {
                                        dependsOn.filterNot { it == ref || it == candidate.title }
                                    } else {
                                        (dependsOn + ref).distinct()
                                    }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = UiTokens.Interactive,
                                    uncheckedColor = UiTokens.BorderStrong,
                                    checkmarkColor = UiTokens.TextOnColor
                                )
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(candidate.title, style = MaterialTheme.typography.bodySmall, color = UiTokens.TextPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDepsDialog = false }) {
                    Text("Done", color = UiTokens.InteractiveOnDark)
                }
            }
        )
    }
}

private fun defaultUpcomingTimeForDate(dateStr: String): String {
    val today = java.time.LocalDate.now()
    if (dateStr != today.toString()) return "09:00"
    val now = java.time.LocalTime.now()
    val plus15 = now.plusMinutes(15)
    val roundedMin = ((plus15.minute + 4) / 5) * 5
    val candidate = if (roundedMin >= 60) {
        if (plus15.hour >= 23) java.time.LocalTime.of(23, 59)
        else plus15.plusHours(1).withMinute(0)
    } else {
        plus15.withMinute(roundedMin)
    }
    return if (candidate.isBefore(now)) "23:59" else "%02d:%02d".format(candidate.hour, candidate.minute)
}

@Composable
private fun DateTimePickerRow(
    label: String,
    dateValue: String,
    timeValue: String?,
    onPickDate: () -> Unit,
    onPickTime: (() -> Unit)?,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = UiTokens.TextSecondary,
            modifier = Modifier.width(68.dp)
        )
        OutlinedButton(
            onClick = onPickDate,
            shape = RectangleShape,
            colors = uiOutlinedButtonColors(),
            border = uiOutlinedButtonBorder(),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.weight(1f).height(36.dp)
        ) {
            Text(
                dateValue.ifBlank { "Set date" },
                style = UiMonoStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onPickTime != null) {
            OutlinedButton(
                onClick = onPickTime,
                shape = RectangleShape,
                colors = uiOutlinedButtonColors(),
                border = uiOutlinedButtonBorder(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.weight(0.7f).height(36.dp)
            ) {
                Text(
                    timeValue?.takeIf { it.isNotBlank() } ?: "Time",
                    style = UiMonoStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Spacer(Modifier.weight(0.7f))
        }
        if (dateValue.isNotBlank() || !timeValue.isNullOrBlank()) {
            IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Clear $label", tint = UiTokens.TextSecondary, modifier = Modifier.size(16.dp))
            }
        } else {
            Spacer(Modifier.size(28.dp))
        }
    }
}
