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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.taskutil.core.config.SpaceDefinition
import dev.taskutil.core.model.NewTaskRequest
import dev.taskutil.core.model.OnCompletionAction
import dev.taskutil.core.model.ProjectItem
import dev.taskutil.core.model.RecurrenceRule
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskStatus
import dev.taskutil.core.parser.QuickCaptureParser
import dev.taskutil.core.service.MetadataBucket
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

private enum class QuickDateTarget {
    DUE,
    SCHEDULED,
    START,
    REMINDER
}

private enum class ExtraQuickProperty(val menuLabel: String) {
    DESCRIPTION("Description"),
    REMINDER("Reminder"),
    SCHEDULED("Scheduled Date"),
    START("Start Date"),
    DURATION("Duration"),
    RECURRENCE("Repeat / Recurrence"),
    TAGS("Tags (#)"),
    CONTEXTS("Contexts (@)"),
    ON_COMPLETION("On Completion"),
    SAVE_FORMAT("Save Format")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickCaptureSheet(
    allTasks: List<TaskItem> = emptyList(),
    spaces: List<SpaceDefinition> = emptyList(),
    projects: List<ProjectItem>,
    projectSummaries: List<MetadataBucket> = emptyList(),
    tagSummaries: List<MetadataBucket> = emptyList(),
    contextSummaries: List<MetadataBucket> = emptyList(),
    defaultInline: Boolean,
    defaultInlineFile: String,
    initialText: String = "",
    activeSpaceName: String? = null,
    onDismiss: () -> Unit,
    onCreate: (NewTaskRequest) -> Unit,
    onEditTask: (TaskItem) -> Unit = {},
    onUpdateTaskStatus: (TaskItem, TaskStatus) -> Unit = { _, _ -> },
    onOpenProject: (String) -> Unit = {},
    onOpenSpace: (String) -> Unit = {},
    onOpenTag: (String) -> Unit = {},
    onSearchInTasks: (String) -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    var showSearchAbove by remember { mutableStateOf(false) }
    var inputValue by remember(initialText) {
        mutableStateOf(TextFieldValue(initialText, TextRange(initialText.length)))
    }

    var description by remember { mutableStateOf("") }
    var selectedProject by remember { mutableStateOf<String?>(null) }
    var selectedDue by remember { mutableStateOf<String?>(null) }
    var selectedDueTime by remember { mutableStateOf<String?>(null) }
    var selectedScheduled by remember { mutableStateOf<String?>(null) }
    var selectedStart by remember { mutableStateOf<String?>(null) }
    var selectedReminderAt by remember { mutableStateOf<String?>(null) }
    var selectedDuration by remember { mutableStateOf<Int?>(null) }
    var selectedPriority by remember { mutableStateOf(TaskPriority.NONE) }
    var selectedStatus by remember { mutableStateOf(TaskStatus.TODO) }
    var selectedRecurrenceRRule by remember { mutableStateOf<String?>(null) }
    var selectedOnCompletion by remember { mutableStateOf(OnCompletionAction.KEEP) }
    val selectedTags = remember { mutableStateListOf<String>() }
    val selectedContexts = remember { mutableStateListOf<String>() }
    var useInline by remember { mutableStateOf(defaultInline) }

    val revealedExtras = remember { mutableStateListOf<ExtraQuickProperty>() }
    var tagSearch by remember { mutableStateOf("") }
    var contextSearch by remember { mutableStateOf("") }

    var activeDateTarget by remember { mutableStateOf<QuickDateTarget?>(null) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showReminderTimePicker by remember { mutableStateOf(false) }
    var showSyntaxHelp by remember { mutableStateOf(false) }

    val input = inputValue.text
    val today = remember { LocalDate.now() }

    LaunchedEffect(Unit) {
        delay(90)
        runCatching {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val parsedPreview = remember(input) {
        if (input.isBlank()) null else QuickCaptureParser.parse(input)
    }

    val activeToken = remember(inputValue) {
        QuickCaptureSuggestions.detectActiveToken(inputValue.text, inputValue.selection.end)
    }

    val suggestions = remember(activeToken, projects, projectSummaries, tagSummaries, contextSummaries) {
        activeToken?.let { span ->
            QuickCaptureSuggestions.computeSuggestions(
                span = span,
                projects = projects,
                projectSummaries = projectSummaries,
                tagSummaries = tagSummaries,
                contextSummaries = contextSummaries
            )
        }.orEmpty()
    }

    val recentTasks = remember(allTasks) {
        allTasks
            .sortedWith(
                compareBy<TaskItem> { it.status.isTerminal }
                    .thenByDescending { it.modifiedAt ?: it.createdAt ?: it.happensDate ?: "" }
            )
            .take(8)
    }

    val liveQuery = remember(input, parsedPreview) {
        (parsedPreview?.title?.takeIf { it.isNotBlank() } ?: input).trim()
    }

    val liveMatchCount = remember(allTasks, projectSummaries, tagSummaries, liveQuery) {
        if (liveQuery.length < 2) 0
        else {
            val tCount = allTasks.count { task ->
                task.title.contains(liveQuery, ignoreCase = true) ||
                    task.description?.contains(liveQuery, ignoreCase = true) == true ||
                    task.project?.contains(liveQuery, ignoreCase = true) == true ||
                    task.tags.any { it.contains(liveQuery, ignoreCase = true) }
            }
            val pCount = projectSummaries.count { it.name.contains(liveQuery, ignoreCase = true) }
            tCount + pCount
        }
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
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // TaskUtil Omnibar: Recent & Live Search window opening ABOVE the Quick Add composer,
            // driven directly by the single "Quick add or search" field!
            if (showSearchAbove) {
                OmnibarUpperResultsPanel(
                    query = liveQuery,
                    rawInput = input.trim(),
                    allTasks = allTasks,
                    recentTasks = recentTasks,
                    spaces = spaces,
                    projectSummaries = projectSummaries,
                    tagSummaries = tagSummaries,
                    onEditTask = onEditTask,
                    onUpdateTaskStatus = onUpdateTaskStatus,
                    onOpenProject = onOpenProject,
                    onOpenSpace = onOpenSpace,
                    onOpenTag = onOpenTag,
                    onSearchInTasks = onSearchInTasks,
                    onClose = { showSearchAbove = false }
                )
            }

            // Quick Add Header Row (fixed-size buttons on the right so layout never shifts)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "OMNIBAR",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = UiTokens.TextPrimary,
                        maxLines = 1
                    )
                    if (!activeSpaceName.isNullOrBlank()) {
                        UiBadge(
                            text = activeSpaceName,
                            containerColor = UiTokens.InfoSurface,
                            contentColor = UiTokens.InteractiveOnDark,
                            borderColor = UiTokens.Interactive
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val searchPillLabel = if (liveQuery.length >= 2 && liveMatchCount > 0) {
                        "Search ($liveMatchCount)"
                    } else {
                        "Search"
                    }
                    UiTogglePill(
                        label = searchPillLabel,
                        selected = showSearchAbove,
                        onClick = { showSearchAbove = !showSearchAbove },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Toggle Search & Recent",
                                tint = if (showSearchAbove) UiTokens.InteractiveOnDark else UiTokens.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(UiTokens.Layer02, RectangleShape)
                            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                            .clickable { showSyntaxHelp = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                            contentDescription = "Syntax cheat sheet",
                            tint = UiTokens.InteractiveOnDark,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Unified Omnibar Composer Box ("Quick add or search")
            UiBoxSection {
                OutlinedTextField(
                    value = inputValue,
                    onValueChange = { inputValue = it },
                    placeholder = { Text("Quick add or search") },
                    trailingIcon = {
                        if (inputValue.text.isNotEmpty()) {
                            IconButton(
                                onClick = { inputValue = TextFieldValue("", TextRange.Zero) },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(15.dp))
                            }
                        }
                    },
                    singleLine = false,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (input.isNotBlank()) {
                                submitNewTask(
                                    input = input,
                                    today = today,
                                    selectedStatus = selectedStatus,
                                    description = description,
                                    selectedDue = selectedDue,
                                    selectedDueTime = selectedDueTime,
                                    selectedScheduled = selectedScheduled,
                                    selectedStart = selectedStart,
                                    selectedReminderAt = selectedReminderAt,
                                    selectedDuration = selectedDuration,
                                    selectedProject = selectedProject,
                                    selectedPriority = selectedPriority,
                                    selectedTags = selectedTags,
                                    selectedContexts = selectedContexts,
                                    selectedRecurrenceRRule = selectedRecurrenceRRule,
                                    selectedOnCompletion = selectedOnCompletion,
                                    useInline = useInline,
                                    defaultInlineFile = defaultInlineFile,
                                    onCreate = onCreate
                                )
                            }
                        }
                    ),
                    shape = RectangleShape,
                    colors = uiTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )

                val showDescField = ExtraQuickProperty.DESCRIPTION in revealedExtras || description.isNotEmpty()
                if (showDescField) {
                    OutlinedTextField(
                        value = description,
                        onValueChange = {
                            description = it
                            if (it.isNotBlank() && useInline) {
                                useInline = false
                            }
                        },
                        placeholder = { Text("Description…") },
                        trailingIcon = {
                            if (description.isEmpty()) {
                                IconButton(
                                    onClick = { revealedExtras.remove(ExtraQuickProperty.DESCRIPTION) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Hide description", modifier = Modifier.size(14.dp))
                                }
                            }
                        },
                        singleLine = false,
                        minLines = 2,
                        maxLines = 5,
                        shape = RectangleShape,
                        colors = uiTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .clickable {
                                if (ExtraQuickProperty.DESCRIPTION !in revealedExtras) {
                                    revealedExtras.add(ExtraQuickProperty.DESCRIPTION)
                                }
                                if (useInline) useInline = false
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = UiTokens.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Add description",
                            style = MaterialTheme.typography.labelMedium,
                            color = UiTokens.TextSecondary
                        )
                    }
                }

                if (parsedPreview != null) {
                    val hasNlpTokens = parsedPreview.dueDate != null || parsedPreview.dueTime != null ||
                        parsedPreview.scheduledDate != null || parsedPreview.startDate != null ||
                        parsedPreview.durationMinutes != null || parsedPreview.project != null ||
                        parsedPreview.priority != TaskPriority.NONE ||
                        parsedPreview.contexts.isNotEmpty() || parsedPreview.tags.isNotEmpty() ||
                        parsedPreview.recurrence != null || parsedPreview.reminderAt != null

                    if (hasNlpTokens) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (parsedPreview.dueDate != null || parsedPreview.dueTime != null) {
                                val label = buildString {
                                    append("Due ")
                                    append(parsedPreview.dueDate ?: "Today")
                                    if (!parsedPreview.dueTime.isNullOrBlank()) append(" ${parsedPreview.dueTime}")
                                }
                                UiBadge(text = label)
                            }
                            parsedPreview.scheduledDate?.let { sd ->
                                val st = parsedPreview.scheduledTime?.let { " $it" }.orEmpty()
                                UiBadge(
                                    text = "~$sd$st",
                                    containerColor = UiTokens.WarningSurface,
                                    contentColor = UiTokens.WarningText,
                                    borderColor = UiTokens.SupportWarning.copy(alpha = 0.45f)
                                )
                            }
                            parsedPreview.startDate?.let { stDate ->
                                UiBadge(text = "Start $stDate")
                            }
                            parsedPreview.durationMinutes?.let { dur ->
                                UiBadge(text = "${dur}m")
                            }
                            parsedPreview.project?.let { proj ->
                                UiBadge(
                                    text = "[[$proj]]",
                                    containerColor = UiTokens.InfoSurface,
                                    contentColor = UiTokens.TextPrimary,
                                    borderColor = UiTokens.Interactive
                                )
                            }
                            if (parsedPreview.priority != TaskPriority.NONE) {
                                UiBadge(
                                    text = "${parsedPreview.priority.nerdGlyph()} ${parsedPreview.priority.displayName}",
                                    contentColor = parsedPreview.priority.uiColor()
                                )
                            }
                            parsedPreview.contexts.forEach { ctx ->
                                UiBadge(text = "@$ctx", contentColor = UiTokens.InfoText)
                            }
                            parsedPreview.tags.forEach { tag ->
                                UiBadge(text = "#$tag", contentColor = UiTokens.InteractiveOnDark)
                            }
                            parsedPreview.recurrence?.let { rec ->
                                UiBadge(text = "\uF021 ${rec.toEmojiPhrase()}")
                            }
                            parsedPreview.reminderAt?.let { rem ->
                                UiBadge(
                                    text = "⏰ ${rem.replace('T', ' ')}",
                                    containerColor = UiTokens.InfoSurface,
                                    contentColor = UiTokens.InteractiveOnDark,
                                    borderColor = UiTokens.Interactive
                                )
                            }
                        }
                    }
                }
            }

            // Live Token Suggestions Band
            if (activeToken != null && suggestions.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(UiTokens.Layer02, RectangleShape)
                        .border(UiTokens.BorderWidth, UiTokens.Interactive, RectangleShape)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    UiSectionEyebrow(
                        text = "SUGGESTIONS · ${activeToken.kind.sectionLabel}",
                        color = UiTokens.InteractiveOnDark
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(suggestions, key = { "${it.kind}:${it.insertText}" }) { item ->
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .background(UiTokens.Layer01, RectangleShape)
                                    .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                                    .clickable {
                                        val (newText, newCursor) = QuickCaptureSuggestions.applySuggestion(
                                            text = inputValue.text,
                                            span = activeToken,
                                            suggestion = item
                                        )
                                        inputValue = TextFieldValue(newText, TextRange(newCursor))
                                    }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!item.colorHex.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(parseHexColor(item.colorHex), RectangleShape)
                                    )
                                }
                                Text(
                                    text = item.label,
                                    style = UiMonoStyle.copy(fontSize = 12.sp),
                                    color = UiTokens.TextPrimary
                                )
                                val meta = item.count?.toString() ?: item.subtitle
                                if (!meta.isNullOrBlank()) {
                                    Text(
                                        text = meta,
                                        style = UiMonoStyle,
                                        color = UiTokens.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Uniform 36.dp TaskUtil-style Property Pills (open from bottom sheet) + "+ Add property"
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UiQuickPropertyPill(
                    defaultLabel = "To Do",
                    activeValue = selectedStatus.displayName,
                    isDefault = selectedStatus == TaskStatus.TODO,
                    leadingContent = {
                        UiTaskStatusBox(status = selectedStatus, boxSize = 14.dp, onStatusChange = null)
                    }
                ) { dismiss ->
                    TaskStatus.entries.filterNot { it.isTerminal }.forEach { st ->
                        UiDropdownMenuItem(
                            text = st.displayName,
                            selected = selectedStatus == st,
                            leadingContent = {
                                UiTaskStatusBox(status = st, boxSize = 16.dp, onStatusChange = null)
                            }
                        ) {
                            selectedStatus = st; dismiss()
                        }
                    }
                }

                UiQuickPropertyPill(
                    defaultLabel = "Priority",
                    activeValue = selectedPriority.displayName,
                    isDefault = selectedPriority == TaskPriority.NONE,
                    leadingContent = {
                        UiPriorityIcon(priority = selectedPriority)
                    }
                ) { dismiss ->
                    TaskPriority.entries.forEach { prio ->
                        UiDropdownMenuItem(
                            text = prio.displayName,
                            selected = selectedPriority == prio,
                            leadingContent = {
                                UiPriorityIcon(priority = prio)
                            }
                        ) {
                            selectedPriority = prio; dismiss()
                        }
                    }
                }

                UiProjectDropdownPill(
                    selectedProject = selectedProject,
                    projects = projects,
                    projectSummaries = projectSummaries,
                    allowClear = true,
                    label = "Project",
                    compactDefault = true,
                    onSelect = { selectedProject = it }
                )

                val dueActiveText = buildString {
                    when (selectedDue) {
                        today.toString() -> append("Today")
                        today.plusDays(1).toString() -> append("Tomorrow")
                        null -> if (selectedDueTime != null) append("Today")
                        else -> append(selectedDue)
                    }
                    if (selectedDueTime != null) append(" $selectedDueTime")
                }
                UiQuickPropertyPill(
                    defaultLabel = "Due",
                    activeValue = dueActiveText,
                    isDefault = selectedDue == null && selectedDueTime == null,
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Event,
                            contentDescription = null,
                            tint = UiTokens.InteractiveOnDark,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                ) { dismiss ->
                    val nextMon = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).toString()
                    val nextWeek = today.plusWeeks(1).toString()
                    UiDropdownMenuItem("Today ($today)", selected = selectedDue == today.toString()) {
                        selectedDue = today.toString(); dismiss()
                    }
                    UiDropdownMenuItem("Tomorrow (${today.plusDays(1)})", selected = selectedDue == today.plusDays(1).toString()) {
                        selectedDue = today.plusDays(1).toString(); dismiss()
                    }
                    UiDropdownMenuItem("Next Monday ($nextMon)", selected = selectedDue == nextMon) {
                        selectedDue = nextMon; dismiss()
                    }
                    UiDropdownMenuItem("Next Week ($nextWeek)", selected = selectedDue == nextWeek) {
                        selectedDue = nextWeek; dismiss()
                    }
                    UiDropdownMenuItem("Pick Date…") {
                        dismiss(); activeDateTarget = QuickDateTarget.DUE
                    }
                    UiDropdownMenuItem(
                        text = selectedDueTime?.let { "Change Time ($it)…" } ?: "Set Time…",
                        selected = selectedDueTime != null
                    ) {
                        dismiss(); showTimePicker = true
                    }
                    if (selectedDue != null || selectedDueTime != null) {
                        UiDropdownMenuItem("Clear Due") {
                            selectedDue = null; selectedDueTime = null; dismiss()
                        }
                    }
                }

                if (ExtraQuickProperty.REMINDER in revealedExtras || selectedReminderAt != null) {
                    UiQuickPropertyPill(
                        defaultLabel = "Reminder",
                        activeValue = selectedReminderAt?.replace('T', ' ').orEmpty(),
                        isDefault = selectedReminderAt == null,
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = null,
                                tint = UiTokens.InteractiveOnDark,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    ) { dismiss ->
                        val in1h = LocalDateTime.now().plusHours(1)
                        val in1hStr = "%sT%02d:%02d".format(in1h.toLocalDate(), in1h.hour, in1h.minute)
                        val today18 = "${today}T18:00"
                        val tomorrow09 = "${today.plusDays(1)}T09:00"
                        UiDropdownMenuItem("In 1 hour (${in1hStr.replace('T', ' ')})", selected = selectedReminderAt == in1hStr) {
                            selectedReminderAt = in1hStr; dismiss()
                        }
                        UiDropdownMenuItem("Today 18:00", selected = selectedReminderAt == today18) {
                            selectedReminderAt = today18; dismiss()
                        }
                        UiDropdownMenuItem("Tomorrow 09:00", selected = selectedReminderAt == tomorrow09) {
                            selectedReminderAt = tomorrow09; dismiss()
                        }
                        UiDropdownMenuItem("Pick Date…") {
                            dismiss(); activeDateTarget = QuickDateTarget.REMINDER
                        }
                        UiDropdownMenuItem("Set Time…") {
                            dismiss(); showReminderTimePicker = true
                        }
                        if (selectedReminderAt != null) {
                            UiDropdownMenuItem("Clear / Remove") {
                                selectedReminderAt = null
                                revealedExtras.remove(ExtraQuickProperty.REMINDER)
                                dismiss()
                            }
                        }
                    }
                }

                if (ExtraQuickProperty.SCHEDULED in revealedExtras || selectedScheduled != null) {
                    UiQuickPropertyPill(
                        defaultLabel = "Scheduled",
                        activeValue = "~${selectedScheduled.orEmpty()}",
                        isDefault = selectedScheduled == null
                    ) { dismiss ->
                        UiDropdownMenuItem("Today ($today)", selected = selectedScheduled == today.toString()) {
                            selectedScheduled = today.toString(); dismiss()
                        }
                        UiDropdownMenuItem("Tomorrow (${today.plusDays(1)})", selected = selectedScheduled == today.plusDays(1).toString()) {
                            selectedScheduled = today.plusDays(1).toString(); dismiss()
                        }
                        UiDropdownMenuItem("Pick Date…") {
                            dismiss(); activeDateTarget = QuickDateTarget.SCHEDULED
                        }
                        UiDropdownMenuItem("Clear / Remove") {
                            selectedScheduled = null
                            revealedExtras.remove(ExtraQuickProperty.SCHEDULED)
                            dismiss()
                        }
                    }
                }

                if (ExtraQuickProperty.START in revealedExtras || selectedStart != null) {
                    UiQuickPropertyPill(
                        defaultLabel = "Start",
                        activeValue = "Start ${selectedStart.orEmpty()}",
                        isDefault = selectedStart == null
                    ) { dismiss ->
                        UiDropdownMenuItem("Today ($today)", selected = selectedStart == today.toString()) {
                            selectedStart = today.toString(); dismiss()
                        }
                        UiDropdownMenuItem("Tomorrow (${today.plusDays(1)})", selected = selectedStart == today.plusDays(1).toString()) {
                            selectedStart = today.plusDays(1).toString(); dismiss()
                        }
                        UiDropdownMenuItem("Pick Date…") {
                            dismiss(); activeDateTarget = QuickDateTarget.START
                        }
                        UiDropdownMenuItem("Clear / Remove") {
                            selectedStart = null
                            revealedExtras.remove(ExtraQuickProperty.START)
                            dismiss()
                        }
                    }
                }

                if (ExtraQuickProperty.DURATION in revealedExtras || selectedDuration != null) {
                    val durLabel = selectedDuration?.let { if (it >= 60 && it % 60 == 0) "${it / 60}h" else "${it}m" }.orEmpty()
                    UiQuickPropertyPill(
                        defaultLabel = "Duration",
                        activeValue = durLabel,
                        isDefault = selectedDuration == null,
                        leadingContent = {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = UiTokens.InteractiveOnDark, modifier = Modifier.size(14.dp))
                        }
                    ) { dismiss ->
                        listOf(15 to "15m", 30 to "30m", 45 to "45m", 60 to "1h", 90 to "90m", 120 to "2h").forEach { (mins, text) ->
                            UiDropdownMenuItem(text, selected = selectedDuration == mins) {
                                selectedDuration = mins; dismiss()
                            }
                        }
                        UiDropdownMenuItem("Clear / Remove") {
                            selectedDuration = null
                            revealedExtras.remove(ExtraQuickProperty.DURATION)
                            dismiss()
                        }
                    }
                }

                if (ExtraQuickProperty.RECURRENCE in revealedExtras || selectedRecurrenceRRule != null) {
                    val recPresets = listOf(
                        "FREQ=DAILY" to "Daily",
                        "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR" to "Weekdays",
                        "FREQ=WEEKLY" to "Weekly",
                        "FREQ=MONTHLY" to "Monthly",
                        "FREQ=YEARLY" to "Yearly"
                    )
                    val recActiveLabel = recPresets.firstOrNull { it.first == selectedRecurrenceRRule }?.second ?: selectedRecurrenceRRule.orEmpty()
                    UiQuickPropertyPill(
                        defaultLabel = "Repeat",
                        activeValue = recActiveLabel,
                        isDefault = selectedRecurrenceRRule == null,
                        leadingContent = {
                            Icon(Icons.Default.Repeat, contentDescription = null, tint = UiTokens.InteractiveOnDark, modifier = Modifier.size(14.dp))
                        }
                    ) { dismiss ->
                        recPresets.forEach { (rrule, label) ->
                            UiDropdownMenuItem(label, selected = selectedRecurrenceRRule == rrule) {
                                selectedRecurrenceRRule = rrule; dismiss()
                            }
                        }
                        UiDropdownMenuItem("Clear / Remove") {
                            selectedRecurrenceRRule = null
                            revealedExtras.remove(ExtraQuickProperty.RECURRENCE)
                            dismiss()
                        }
                    }
                }

                if (ExtraQuickProperty.TAGS in revealedExtras || selectedTags.isNotEmpty()) {
                    UiQuickPropertyPill(
                        defaultLabel = "Tags",
                        activeValue = selectedTags.joinToString(" ") { "#$it" },
                        isDefault = selectedTags.isEmpty()
                    ) { dismiss ->
                        OutlinedTextField(
                            value = tagSearch,
                            onValueChange = { tagSearch = it },
                            placeholder = { Text("Search or Query", style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            shape = RectangleShape,
                            colors = uiTextFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        val cleanQ = tagSearch.trim().removePrefix("#")
                        if (cleanQ.isNotEmpty() && tagSummaries.none { it.name.equals(cleanQ, ignoreCase = true) }) {
                            UiDropdownMenuItem("Add #$cleanQ") {
                                if (cleanQ !in selectedTags) selectedTags.add(cleanQ)
                                tagSearch = ""
                            }
                        }
                        val filteredTags = tagSummaries
                            .filter { cleanQ.isEmpty() || it.name.contains(cleanQ, ignoreCase = true) }
                            .sortedByDescending { it.openCount + it.completedCount }
                            .take(15)
                        filteredTags.forEach { bucket ->
                            val isSel = bucket.name in selectedTags
                            UiDropdownMenuItem(
                                text = "#${bucket.name}",
                                selected = isSel,
                                trailingCount = (bucket.openCount + bucket.completedCount).takeIf { it > 0 }
                            ) {
                                if (isSel) selectedTags.remove(bucket.name) else selectedTags.add(bucket.name)
                            }
                        }
                        if (selectedTags.isNotEmpty()) {
                            UiDropdownMenuItem("Clear Tags") {
                                selectedTags.clear()
                                revealedExtras.remove(ExtraQuickProperty.TAGS)
                                dismiss()
                            }
                        }
                    }
                }

                if (ExtraQuickProperty.CONTEXTS in revealedExtras || selectedContexts.isNotEmpty()) {
                    UiQuickPropertyPill(
                        defaultLabel = "Contexts",
                        activeValue = selectedContexts.joinToString(" ") { "@$it" },
                        isDefault = selectedContexts.isEmpty()
                    ) { dismiss ->
                        OutlinedTextField(
                            value = contextSearch,
                            onValueChange = { contextSearch = it },
                            placeholder = { Text("Search or Query", style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            shape = RectangleShape,
                            colors = uiTextFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        val cleanQ = contextSearch.trim().removePrefix("@")
                        if (cleanQ.isNotEmpty() && contextSummaries.none { it.name.equals(cleanQ, ignoreCase = true) }) {
                            UiDropdownMenuItem("Add @$cleanQ") {
                                if (cleanQ !in selectedContexts) selectedContexts.add(cleanQ)
                                contextSearch = ""
                            }
                        }
                        val filteredCtx = contextSummaries
                            .filter { cleanQ.isEmpty() || it.name.contains(cleanQ, ignoreCase = true) }
                            .sortedByDescending { it.openCount + it.completedCount }
                            .take(15)
                        filteredCtx.forEach { bucket ->
                            val isSel = bucket.name in selectedContexts
                            UiDropdownMenuItem(
                                text = "@${bucket.name}",
                                selected = isSel,
                                trailingCount = (bucket.openCount + bucket.completedCount).takeIf { it > 0 }
                            ) {
                                if (isSel) selectedContexts.remove(bucket.name) else selectedContexts.add(bucket.name)
                            }
                        }
                        if (selectedContexts.isNotEmpty()) {
                            UiDropdownMenuItem("Clear Contexts") {
                                selectedContexts.clear()
                                revealedExtras.remove(ExtraQuickProperty.CONTEXTS)
                                dismiss()
                            }
                        }
                    }
                }

                if (ExtraQuickProperty.ON_COMPLETION in revealedExtras || selectedOnCompletion != OnCompletionAction.KEEP) {
                    UiQuickPropertyPill(
                        defaultLabel = "On Complete",
                        activeValue = "On Done: ${selectedOnCompletion.yamlValue.replaceFirstChar { it.uppercase() }}",
                        isDefault = selectedOnCompletion == OnCompletionAction.KEEP
                    ) { dismiss ->
                        OnCompletionAction.entries.forEach { act ->
                            UiDropdownMenuItem(
                                text = act.yamlValue.replaceFirstChar { it.uppercase() },
                                selected = selectedOnCompletion == act
                            ) {
                                selectedOnCompletion = act
                                if (act == OnCompletionAction.KEEP) revealedExtras.remove(ExtraQuickProperty.ON_COMPLETION)
                                dismiss()
                            }
                        }
                    }
                }

                if (ExtraQuickProperty.SAVE_FORMAT in revealedExtras || useInline != defaultInline) {
                    UiQuickPropertyPill(
                        defaultLabel = "Save Format",
                        activeValue = if (useInline) "Inline ($defaultInlineFile)" else "TaskNote",
                        isDefault = false
                    ) { dismiss ->
                        UiDropdownMenuItem("TaskNote file (Tasks/*.md)", selected = !useInline) {
                            useInline = false; dismiss()
                        }
                        UiDropdownMenuItem("Inline Bracket ($defaultInlineFile)", selected = useInline) {
                            useInline = true; dismiss()
                        }
                    }
                }

                // "+ Add property" Button
                val availableExtras = ExtraQuickProperty.entries.filter { prop ->
                    when (prop) {
                        ExtraQuickProperty.DESCRIPTION -> prop !in revealedExtras && description.isEmpty()
                        ExtraQuickProperty.REMINDER -> prop !in revealedExtras && selectedReminderAt == null
                        ExtraQuickProperty.SCHEDULED -> prop !in revealedExtras && selectedScheduled == null
                        ExtraQuickProperty.START -> prop !in revealedExtras && selectedStart == null
                        ExtraQuickProperty.DURATION -> prop !in revealedExtras && selectedDuration == null
                        ExtraQuickProperty.RECURRENCE -> prop !in revealedExtras && selectedRecurrenceRRule == null
                        ExtraQuickProperty.TAGS -> prop !in revealedExtras && selectedTags.isEmpty()
                        ExtraQuickProperty.CONTEXTS -> prop !in revealedExtras && selectedContexts.isEmpty()
                        ExtraQuickProperty.ON_COMPLETION -> prop !in revealedExtras && selectedOnCompletion == OnCompletionAction.KEEP
                        ExtraQuickProperty.SAVE_FORMAT -> prop !in revealedExtras && useInline == defaultInline
                    }
                }
                if (availableExtras.isNotEmpty()) {
                    UiQuickPropertyPill(
                        defaultLabel = "Add property",
                        activeValue = "Add property",
                        isDefault = true
                    ) { dismiss ->
                        availableExtras.forEach { extra ->
                            UiDropdownMenuItem(text = extra.menuLabel) {
                                if (extra !in revealedExtras) revealedExtras.add(extra)
                                if (extra == ExtraQuickProperty.DESCRIPTION && useInline) {
                                    useInline = false
                                }
                                if (extra == ExtraQuickProperty.SCHEDULED) {
                                    activeDateTarget = QuickDateTarget.SCHEDULED
                                }
                                if (extra == ExtraQuickProperty.START) {
                                    activeDateTarget = QuickDateTarget.START
                                }
                                dismiss()
                            }
                        }
                    }
                }
            }

            // Footer Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RectangleShape,
                    colors = uiOutlinedButtonColors(),
                    border = uiOutlinedButtonBorder(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        submitNewTask(
                            input = input,
                            today = today,
                            selectedStatus = selectedStatus,
                            description = description,
                            selectedDue = selectedDue,
                            selectedDueTime = selectedDueTime,
                            selectedScheduled = selectedScheduled,
                            selectedStart = selectedStart,
                            selectedReminderAt = selectedReminderAt,
                            selectedDuration = selectedDuration,
                            selectedProject = selectedProject,
                            selectedPriority = selectedPriority,
                            selectedTags = selectedTags,
                            selectedContexts = selectedContexts,
                            selectedRecurrenceRRule = selectedRecurrenceRRule,
                            selectedOnCompletion = selectedOnCompletion,
                            useInline = useInline,
                            defaultInlineFile = defaultInlineFile,
                            onCreate = onCreate
                        )
                    },
                    enabled = input.isNotBlank(),
                    shape = RectangleShape,
                    colors = uiPrimaryButtonColors(),
                    border = uiBorderStroke(
                        color = if (input.isNotBlank()) UiTokens.InteractiveOnDark else UiTokens.BorderSubtle
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Text("Add Task")
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (showSyntaxHelp) {
        UiSyntaxCheatSheetDialog(onDismiss = { showSyntaxHelp = false })
    }

    activeDateTarget?.let { target ->
        val initial = when (target) {
            QuickDateTarget.DUE -> selectedDue ?: parsedPreview?.dueDate
            QuickDateTarget.SCHEDULED -> selectedScheduled ?: parsedPreview?.scheduledDate
            QuickDateTarget.START -> selectedStart ?: parsedPreview?.startDate
            QuickDateTarget.REMINDER -> selectedReminderAt?.substringBefore('T') ?: parsedPreview?.reminderAt?.substringBefore('T')
        }
        TaskDatePickerDialog(
            initialDate = initial,
            onDismiss = { activeDateTarget = null },
            onConfirm = { dateStr ->
                when (target) {
                    QuickDateTarget.DUE -> selectedDue = dateStr
                    QuickDateTarget.SCHEDULED -> selectedScheduled = dateStr
                    QuickDateTarget.START -> selectedStart = dateStr
                    QuickDateTarget.REMINDER -> {
                        val existingTime = selectedReminderAt?.substringAfter('T', "")?.takeIf { it.isNotBlank() }
                            ?: if (dateStr == today.toString()) {
                                val plus15 = LocalTime.now().plusMinutes(15)
                                "%02d:%02d".format(plus15.hour, plus15.minute)
                            } else "09:00"
                        selectedReminderAt = "${dateStr}T$existingTime"
                    }
                }
                activeDateTarget = null
            },
            onClear = {
                when (target) {
                    QuickDateTarget.DUE -> selectedDue = null
                    QuickDateTarget.SCHEDULED -> selectedScheduled = null
                    QuickDateTarget.START -> selectedStart = null
                    QuickDateTarget.REMINDER -> selectedReminderAt = null
                }
                activeDateTarget = null
            }
        )
    }

    if (showReminderTimePicker) {
        TaskTimePickerDialog(
            initialTime = selectedReminderAt?.substringAfter('T', "")?.takeIf { it.isNotBlank() },
            onDismiss = { showReminderTimePicker = false },
            onConfirm = { timeStr ->
                val baseDate = selectedReminderAt?.substringBefore('T', "")?.takeIf { it.isNotBlank() }
                    ?: selectedDue
                    ?: selectedScheduled
                    ?: run {
                        val pickedTime = runCatching { LocalTime.parse(timeStr) }.getOrNull()
                        if (pickedTime != null && pickedTime.isBefore(LocalTime.now().minusMinutes(1))) {
                            today.plusDays(1).toString()
                        } else {
                            today.toString()
                        }
                    }
                selectedReminderAt = "${baseDate}T$timeStr"
                showReminderTimePicker = false
            },
            onClear = {
                selectedReminderAt = null
                showReminderTimePicker = false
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

private fun submitNewTask(
    input: String,
    today: LocalDate,
    selectedStatus: TaskStatus,
    description: String,
    selectedDue: String?,
    selectedDueTime: String?,
    selectedScheduled: String?,
    selectedStart: String?,
    selectedReminderAt: String?,
    selectedDuration: Int?,
    selectedProject: String?,
    selectedPriority: TaskPriority,
    selectedTags: List<String>,
    selectedContexts: List<String>,
    selectedRecurrenceRRule: String?,
    selectedOnCompletion: OnCompletionAction,
    useInline: Boolean,
    defaultInlineFile: String,
    onCreate: (NewTaskRequest) -> Unit
) {
    val base = QuickCaptureParser.parse(input)
    val effTime = selectedDueTime ?: base.dueTime
    val effDue = selectedDue ?: base.dueDate ?: if (effTime != null && base.scheduledDate == null && selectedScheduled == null) today.toString() else null
    val effDesc = description.trim().takeIf { it.isNotEmpty() }
    val saveInline = useInline && effDesc == null
    onCreate(
        base.copy(
            status = selectedStatus,
            description = effDesc,
            dueDate = effDue,
            dueTime = effTime,
            scheduledDate = selectedScheduled ?: base.scheduledDate,
            startDate = selectedStart ?: base.startDate,
            reminderAt = selectedReminderAt ?: base.reminderAt,
            durationMinutes = selectedDuration ?: base.durationMinutes,
            project = selectedProject ?: base.project,
            priority = if (selectedPriority != TaskPriority.NONE) selectedPriority else base.priority,
            tags = (base.tags + selectedTags).distinct(),
            contexts = (base.contexts + selectedContexts).distinct(),
            recurrence = selectedRecurrenceRRule?.let { RecurrenceRule.parse(it) } ?: base.recurrence,
            onCompletion = if (selectedOnCompletion != OnCompletionAction.KEEP) selectedOnCompletion else base.onCompletion,
            inlineFileRelativePath = if (saveInline) defaultInlineFile else null
        )
    )
}

/**
 * TaskUtil 3.1.2-style Omnibar results & recents window rendered ABOVE the Quick Add composer,
 * driven directly by the single "Quick add or search" input field (no duplicate search input).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OmnibarUpperResultsPanel(
    query: String,
    rawInput: String,
    allTasks: List<TaskItem>,
    recentTasks: List<TaskItem>,
    spaces: List<SpaceDefinition>,
    projectSummaries: List<MetadataBucket>,
    tagSummaries: List<MetadataBucket>,
    onEditTask: (TaskItem) -> Unit,
    onUpdateTaskStatus: (TaskItem, TaskStatus) -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenSpace: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    onSearchInTasks: (String) -> Unit,
    onClose: () -> Unit
) {
    val q = query.trim()
    val matchingTasks = remember(allTasks, recentTasks, q) {
        if (q.isEmpty()) recentTasks.take(5)
        else allTasks.filter { task ->
            task.title.contains(q, ignoreCase = true) ||
                task.description?.contains(q, ignoreCase = true) == true ||
                task.project?.contains(q, ignoreCase = true) == true ||
                task.tags.any { it.contains(q, ignoreCase = true) } ||
                task.contexts.any { it.contains(q, ignoreCase = true) }
        }.take(8)
    }
    val matchingProjects = remember(projectSummaries, q) {
        val sorted = projectSummaries.sortedByDescending { it.openCount + it.completedCount }
        if (q.isEmpty()) sorted.take(5)
        else sorted.filter { it.name.contains(q, ignoreCase = true) }.take(5)
    }
    val matchingSpaces = remember(spaces, q) {
        val visible = spaces.filterNot { it.hidden }
        if (q.isEmpty()) visible.take(3)
        else visible.filter { it.name.contains(q, ignoreCase = true) || it.slug.contains(q, ignoreCase = true) }.take(4)
    }
    val matchingTags = remember(tagSummaries, q) {
        if (q.isEmpty()) emptyList()
        else tagSummaries.filter { it.name.contains(q.removePrefix("#"), ignoreCase = true) }.take(5)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(UiTokens.Background, RectangleShape)
            .border(UiTokens.BorderWidth, UiTokens.Interactive, RectangleShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UiSectionEyebrow(
                text = if (q.isEmpty()) "RECENT" else "OMNIBAR RESULTS · \"$q\"",
                color = UiTokens.InteractiveOnDark,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClose, modifier = Modifier.size(22.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close search results",
                    tint = UiTokens.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Projects, Views & Tags strip
        if (matchingProjects.isNotEmpty() || matchingSpaces.isNotEmpty() || matchingTags.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(matchingProjects, key = { "proj:${it.name}" }) { bucket ->
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .background(UiTokens.Layer01, RectangleShape)
                            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                            .clickable { onOpenProject(bucket.name) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(parseHexColor(bucket.colorHex), RectangleShape)
                        )
                        Text(
                            text = bucket.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = UiTokens.TextPrimary
                        )
                        Text(
                            text = "${bucket.openCount}",
                            style = UiMonoStyle,
                            color = UiTokens.InteractiveOnDark
                        )
                    }
                }
                items(matchingSpaces, key = { "sp:${it.id}" }) { sp ->
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .background(UiTokens.Layer01, RectangleShape)
                            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                            .clickable { onOpenSpace(sp.slug) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "\uF07B",
                            style = UiNerdIconStyle,
                            color = UiTokens.TextSecondary
                        )
                        Text(
                            text = sp.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = UiTokens.TextPrimary
                        )
                    }
                }
                items(matchingTags, key = { "tag:${it.name}" }) { tag ->
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .background(UiTokens.Layer01, RectangleShape)
                            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                            .clickable { onOpenTag(tag.name) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "#${tag.name}",
                            style = UiMonoStyle,
                            color = UiTokens.InteractiveOnDark
                        )
                    }
                }
            }
        }

        // Full search tile (OmnibarFullSearchResult)
        if (rawInput.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(UiTokens.InfoSurface, RectangleShape)
                    .border(UiTokens.BorderWidth, UiTokens.Interactive, RectangleShape)
                    .clickable { onSearchInTasks(rawInput) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = UiTokens.InteractiveOnDark,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Search all tasks for \"$rawInput\"",
                        style = MaterialTheme.typography.labelLarge,
                        color = UiTokens.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = UiTokens.InteractiveOnDark,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Tasks list
        if (matchingTasks.isEmpty()) {
            Text(
                text = if (q.isEmpty()) "Type below in \"Quick add or search\" to search or create." else "No tasks match \"$q\".",
                style = MaterialTheme.typography.bodySmall,
                color = UiTokens.TextSecondary
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 190.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                matchingTasks.forEach { task ->
                    CompactOmnibarTaskRow(
                        task = task,
                        onUpdateStatus = { newStatus -> onUpdateTaskStatus(task, newStatus) },
                        onClick = { onEditTask(task) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactOmnibarTaskRow(
    task: TaskItem,
    onUpdateStatus: (TaskStatus) -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(UiTokens.Layer01, RectangleShape)
            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        UiTaskStatusBox(
            status = task.status,
            boxSize = 16.dp,
            touchTargetSize = 26.dp,
            onStatusChange = onUpdateStatus
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (task.status.isTerminal) UiTokens.TextSecondary else UiTokens.TextPrimary,
                textDecoration = if (task.status.isTerminal) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val metaParts = buildList {
                task.project?.takeIf { it.isNotBlank() }?.let { add("[[$it]]") }
                task.dueDate?.takeIf { it.isNotBlank() }?.let { add(it) }
                if (task.tags.isNotEmpty()) add(task.tags.take(2).joinToString(" ") { "#$it" })
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    style = UiMonoStyle,
                    color = UiTokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (task.priority != TaskPriority.NONE) {
            UiPriorityIcon(priority = task.priority)
        }
    }
}
