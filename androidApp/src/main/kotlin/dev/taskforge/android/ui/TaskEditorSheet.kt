package dev.taskforge.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import dev.taskforge.android.calendar.GoogleCalendarSyncManager
import dev.taskforge.android.storage.AppPreferencesState
import dev.taskforge.android.util.ExternalAppLauncher
import dev.taskforge.core.config.CustomPropertyDef
import dev.taskforge.core.model.OnCompletionAction
import dev.taskforge.core.model.ProjectItem
import dev.taskforge.core.model.RecurrenceRule
import dev.taskforge.core.model.TaskItem
import dev.taskforge.core.model.TaskMutation
import dev.taskforge.core.model.TaskPriority
import dev.taskforge.core.model.TaskStatus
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
    customProperties: List<CustomPropertyDef>,
    preferences: AppPreferencesState,
    onDismiss: () -> Unit,
    onSave: (String, TaskMutation) -> Unit,
    onArchive: (String) -> Unit,
    onDelete: (String) -> Unit,
    onConvertFormat: (String) -> Unit,
    onAddSubtask: (TaskItem, String) -> Unit,
    onToggleSubtask: (TaskItem) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current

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

    val subtasks = remember(allTasks, task.id) {
        allTasks.filter {
            (it.parent != null && it.parent.equals(task.title, ignoreCase = true)) ||
                (task.stableId != null && it.parentId == task.stableId)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (task.isYaml) "Edit Task File" else "Edit Inline Task",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row {
                    TextButton(onClick = { onArchive(task.id) }) {
                        Text("Archive")
                    }
                    TextButton(onClick = { onDelete(task.id) }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Text(
                text = task.source.relativePath,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Quick external actions
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (!ExternalAppLauncher.openInObsidian(context, preferences, task.source.relativePath)) {
                            onShowMessage("Obsidian app is not installed")
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Obsidian")
                }
                OutlinedButton(
                    onClick = {
                        if (!GoogleCalendarSyncManager.openTaskInGoogleCalendar(context, task)) {
                            onShowMessage("No calendar app available")
                        }
                    }
                ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Google Calendar")
                }
                OutlinedButton(onClick = { onConvertFormat(task.id) }) {
                    Text(if (task.isYaml) "Convert to Inline" else "Convert to TaskNote")
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                modifier = Modifier.fillMaxWidth()
            )

            Text("Status", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskStatus.entries.forEach { s ->
                    FilterChip(
                        selected = status == s,
                        onClick = { status = s },
                        label = { Text(s.displayName) }
                    )
                }
            }

            Text("Priority", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskPriority.entries.forEach { p ->
                    FilterChip(
                        selected = priority == p,
                        onClick = { priority = p },
                        label = { Text(p.displayName) }
                    )
                }
            }

            if (projects.isNotEmpty()) {
                Text("Project", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    projects.forEach { proj ->
                        FilterChip(
                            selected = project.equals(proj.name, ignoreCase = true),
                            onClick = {
                                project = if (project.equals(proj.name, ignoreCase = true)) "" else proj.name
                            },
                            label = { Text(proj.name) }
                        )
                    }
                }
            }

            // Date & Time picker rows
            Text("Dates & Time", style = MaterialTheme.typography.labelMedium)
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { durationText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Duration (min)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = recurrenceText,
                    onValueChange = { recurrenceText = it },
                    label = { Text("Recurrence") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text("On Completion", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnCompletionAction.entries.forEach { act ->
                    FilterChip(
                        selected = onCompletion == act,
                        onClick = { onCompletion = act },
                        label = { Text(act.yamlValue.replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (comma)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = contextsText,
                    onValueChange = { contextsText = it },
                    label = { Text("@Contexts (comma)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            // Dependencies
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Dependencies (${dependsOn.size})",
                    style = MaterialTheme.typography.labelMedium
                )
                TextButton(onClick = { showDepsDialog = true }) {
                    Text("Pick Blockers")
                }
            }

            // Subtasks
            Text("Subtasks (${subtasks.size})", style = MaterialTheme.typography.labelMedium)
            subtasks.forEach { child ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(onClick = { onToggleSubtask(child) }, modifier = Modifier.size(28.dp)) {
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
                    Icon(Icons.Default.Add, contentDescription = "Add subtask")
                }
            }

            // Custom properties
            if (propValues.isNotEmpty() || customProperties.isNotEmpty()) {
                Text("Custom Properties", style = MaterialTheme.typography.labelMedium)
                propValues.keys.sorted().forEach { key ->
                    OutlinedTextField(
                        value = propValues[key].orEmpty(),
                        onValueChange = { propValues[key] = it },
                        label = { Text(key) },
                        singleLine = true,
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
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = newPropVal,
                    onValueChange = { newPropVal = it },
                    label = { Text("Value") },
                    singleLine = true,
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
                    Icon(Icons.Default.Add, contentDescription = "Add property")
                }
            }

            if (task.isYaml) {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                if (task.source.relativePath.startsWith("BeautyTasks/")) {
                    OutlinedTextField(
                        value = newLogEntry,
                        onValueChange = { newLogEntry = it },
                        label = { Text("Append to BeautyTasks Details-Logbuch") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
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
                        val existingTime = reminderAt.substringAfter('T', "09:00").ifBlank { "09:00" }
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
            ActiveTimeField.REMINDER -> reminderAt.substringAfter('T', "09:00")
        }
        TaskTimePickerDialog(
            initialTime = init,
            onDismiss = { activeTimeField = null },
            onConfirm = { picked ->
                when (field) {
                    ActiveTimeField.DUE -> dueTime = picked
                    ActiveTimeField.SCHEDULED -> scheduledTime = picked
                    ActiveTimeField.REMINDER -> {
                        val baseDate = reminderAt.substringBefore('T', "").ifBlank {
                            dueDate.ifBlank { java.time.LocalDate.now().toString() }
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
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Text(candidate.title, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDepsDialog = false }) {
                    Text("Done")
                }
            }
        )
    }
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
            modifier = Modifier.width(68.dp)
        )
        OutlinedButton(onClick = onPickDate, modifier = Modifier.weight(1f)) {
            Text(dateValue.ifBlank { "Set date" }, style = MaterialTheme.typography.labelMedium)
        }
        if (onPickTime != null) {
            OutlinedButton(onClick = onPickTime, modifier = Modifier.weight(0.7f)) {
                Text(timeValue?.takeIf { it.isNotBlank() } ?: "Time", style = MaterialTheme.typography.labelMedium)
            }
        }
        if (dateValue.isNotBlank() || !timeValue.isNullOrBlank()) {
            IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Clear $label", modifier = Modifier.size(16.dp))
            }
        }
    }
}
