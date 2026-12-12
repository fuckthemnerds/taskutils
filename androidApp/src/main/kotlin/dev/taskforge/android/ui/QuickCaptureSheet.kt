package dev.taskforge.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.taskforge.core.model.NewTaskRequest
import dev.taskforge.core.model.ProjectItem
import dev.taskforge.core.model.TaskPriority
import dev.taskforge.core.parser.QuickCaptureParser
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickCaptureSheet(
    projects: List<ProjectItem>,
    defaultInline: Boolean,
    defaultInlineFile: String,
    initialText: String = "",
    activeSpaceName: String? = null,
    onDismiss: () -> Unit,
    onCreate: (NewTaskRequest) -> Unit
) {
    var input by remember(initialText) { mutableStateOf(initialText) }
    var selectedProject by remember { mutableStateOf<String?>(null) }
    var selectedDue by remember { mutableStateOf<String?>(null) }
    var selectedDueTime by remember { mutableStateOf<String?>(null) }
    var selectedDuration by remember { mutableStateOf<Int?>(null) }
    var selectedPriority by remember { mutableStateOf(TaskPriority.NONE) }
    var useInline by remember { mutableStateOf(defaultInline) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val parsedPreview = remember(input) {
        if (input.isBlank()) null else QuickCaptureParser.parse(input)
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
                    text = "Quick Capture",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (!activeSpaceName.isNullOrBlank()) {
                    Text(
                        text = "View: $activeSpaceName",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Task (@tomorrow 2-4pm !high #tag [[Project]] every week)") },
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            if (parsedPreview != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val effDue = selectedDue ?: parsedPreview.dueDate
                    val effTime = selectedDueTime ?: parsedPreview.dueTime
                    if (effDue != null || effTime != null) {
                        val label = buildString {
                            append("Due ")
                            append(effDue ?: "Today")
                            if (!effTime.isNullOrBlank()) append(" $effTime")
                        }
                        AssistChip(onClick = {}, label = { Text(label) })
                    }
                    parsedPreview.scheduledDate?.let { sd ->
                        val st = parsedPreview.scheduledTime?.let { " $it" }.orEmpty()
                        AssistChip(onClick = {}, label = { Text("Sched $sd$st") })
                    }
                    parsedPreview.startDate?.let { stDate ->
                        AssistChip(onClick = {}, label = { Text("Start $stDate") })
                    }
                    val effDur = selectedDuration ?: parsedPreview.durationMinutes
                    if (effDur != null) {
                        AssistChip(onClick = {}, label = { Text("${effDur}m") })
                    }
                    (selectedProject ?: parsedPreview.project)?.let {
                        AssistChip(onClick = {}, label = { Text("[[$it]]") })
                    }
                    val effPrio = if (selectedPriority != TaskPriority.NONE) selectedPriority else parsedPreview.priority
                    if (effPrio != TaskPriority.NONE) {
                        AssistChip(onClick = {}, label = { Text(effPrio.displayName) })
                    }
                    parsedPreview.contexts.forEach { ctx ->
                        AssistChip(onClick = {}, label = { Text("@$ctx") })
                    }
                    parsedPreview.tags.forEach { tag ->
                        AssistChip(onClick = {}, label = { Text("#$tag") })
                    }
                    parsedPreview.recurrence?.let {
                        AssistChip(onClick = {}, label = { Text(it.toEmojiPhrase()) })
                    }
                }
            }

            // Quick Due & Time chips
            val today = remember { LocalDate.now() }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "Today" to today.toString(),
                    "Tomorrow" to today.plusDays(1).toString(),
                    "Next Mon" to today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).toString()
                ).forEach { (label, dateStr) ->
                    FilterChip(
                        selected = selectedDue == dateStr,
                        onClick = { selectedDue = if (selectedDue == dateStr) null else dateStr },
                        label = { Text(label) }
                    )
                }
                FilterChip(
                    selected = selectedDue != null && selectedDue !in setOf(
                        today.toString(),
                        today.plusDays(1).toString(),
                        today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).toString()
                    ),
                    onClick = { showDatePicker = true },
                    label = { Text(if (selectedDue != null) "Date: $selectedDue" else "Pick Date…") }
                )
                FilterChip(
                    selected = selectedDueTime != null,
                    onClick = { showTimePicker = true },
                    label = { Text(selectedDueTime?.let { "Time: $it" } ?: "Time…") }
                )
            }

            // Quick Duration chips
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30 to "30m", 60 to "1h", 90 to "90m", 120 to "2h").forEach { (mins, label) ->
                    FilterChip(
                        selected = selectedDuration == mins,
                        onClick = { selectedDuration = if (selectedDuration == mins) null else mins },
                        label = { Text(label) }
                    )
                }
            }

            // Priority chips
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    TaskPriority.LOWEST,
                    TaskPriority.LOW,
                    TaskPriority.MEDIUM,
                    TaskPriority.HIGH,
                    TaskPriority.HIGHEST
                ).forEach { prio ->
                    FilterChip(
                        selected = selectedPriority == prio,
                        onClick = { selectedPriority = if (selectedPriority == prio) TaskPriority.NONE else prio },
                        label = { Text("${prio.emoji ?: ""} ${prio.displayName}".trim()) }
                    )
                }
            }

            // Project chips
            if (projects.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    projects.forEach { proj ->
                        FilterChip(
                            selected = selectedProject == proj.name,
                            onClick = { selectedProject = if (selectedProject == proj.name) null else proj.name },
                            label = { Text(proj.name) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (useInline) "Save inline (Dataview) in $defaultInlineFile" else "Save as TaskNotes task file (Tasks/*.md)",
                    style = MaterialTheme.typography.bodySmall
                )
                Switch(checked = useInline, onCheckedChange = { useInline = it })
            }

            Button(
                onClick = {
                    val base = QuickCaptureParser.parse(input)
                    val effTime = selectedDueTime ?: base.dueTime
                    val effDue = selectedDue ?: base.dueDate ?: if (effTime != null && base.scheduledDate == null) today.toString() else null
                    onCreate(
                        base.copy(
                            dueDate = effDue,
                            dueTime = effTime,
                            durationMinutes = selectedDuration ?: base.durationMinutes,
                            project = selectedProject ?: base.project,
                            priority = if (selectedPriority != TaskPriority.NONE) selectedPriority else base.priority,
                            inlineFileRelativePath = if (useInline) defaultInlineFile else null
                        )
                    )
                },
                enabled = input.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Add Task")
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showDatePicker) {
        TaskDatePickerDialog(
            initialDate = selectedDue ?: parsedPreview?.dueDate,
            onDismiss = { showDatePicker = false },
            onConfirm = { dateStr ->
                selectedDue = dateStr
                showDatePicker = false
            },
            onClear = {
                selectedDue = null
                showDatePicker = false
            }
        )
    }

    if (showTimePicker) {
        TaskTimePickerDialog(
            initialTime = selectedDueTime ?: parsedPreview?.dueTime,
            onDismiss = { showTimePicker = false },
            onConfirm = { timeStr ->
                selectedDueTime = timeStr
                showTimePicker = false
            },
            onClear = {
                selectedDueTime = null
                showTimePicker = false
            }
        )
    }
}
