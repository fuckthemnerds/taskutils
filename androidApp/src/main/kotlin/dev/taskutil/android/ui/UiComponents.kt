package dev.taskutil.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ChipColors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.taskutil.core.model.ProjectItem
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.model.TaskStatus
import dev.taskutil.core.service.MetadataBucket

@Composable
fun uiTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = UiTokens.Field,
    unfocusedContainerColor = UiTokens.Field,
    disabledContainerColor = UiTokens.Layer01,
    errorContainerColor = UiTokens.Field,
    focusedTextColor = UiTokens.TextPrimary,
    unfocusedTextColor = UiTokens.TextPrimary,
    disabledTextColor = UiTokens.TextPlaceholder,
    focusedBorderColor = UiTokens.Interactive,
    unfocusedBorderColor = UiTokens.BorderSubtle,
    errorBorderColor = UiTokens.SupportError,
    focusedLabelColor = UiTokens.InteractiveOnDark,
    unfocusedLabelColor = UiTokens.TextSecondary,
    focusedPlaceholderColor = UiTokens.TextPlaceholder,
    unfocusedPlaceholderColor = UiTokens.TextPlaceholder,
    focusedLeadingIconColor = UiTokens.InteractiveOnDark,
    unfocusedLeadingIconColor = UiTokens.TextSecondary,
    focusedTrailingIconColor = UiTokens.TextPrimary,
    unfocusedTrailingIconColor = UiTokens.TextSecondary,
    cursorColor = UiTokens.InteractiveOnDark
)

@Composable
fun uiFilterChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    containerColor = UiTokens.Layer01,
    labelColor = UiTokens.TextSecondary,
    iconColor = UiTokens.TextSecondary,
    selectedContainerColor = UiTokens.InfoSurface,
    selectedLabelColor = UiTokens.TextPrimary,
    selectedLeadingIconColor = UiTokens.InteractiveOnDark,
    selectedTrailingIconColor = UiTokens.InteractiveOnDark
)

@Composable
fun uiFilterChipBorder(selected: Boolean): BorderStroke = FilterChipDefaults.filterChipBorder(
    enabled = true,
    selected = selected,
    borderColor = UiTokens.BorderSubtle,
    selectedBorderColor = UiTokens.Interactive,
    borderWidth = UiTokens.BorderWidth,
    selectedBorderWidth = UiTokens.BorderWidth
)

@Composable
fun uiAssistChipColors(): ChipColors = AssistChipDefaults.assistChipColors(
    containerColor = UiTokens.Layer01,
    labelColor = UiTokens.TextPrimary,
    leadingIconContentColor = UiTokens.InteractiveOnDark,
    trailingIconContentColor = UiTokens.TextSecondary
)

@Composable
fun uiAssistChipBorder(): BorderStroke = AssistChipDefaults.assistChipBorder(
    enabled = true,
    borderColor = UiTokens.BorderSubtle,
    borderWidth = UiTokens.BorderWidth
)

@Composable
fun uiPrimaryButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = UiTokens.Interactive,
    contentColor = UiTokens.TextOnColor,
    disabledContainerColor = UiTokens.Layer02,
    disabledContentColor = UiTokens.TextPlaceholder
)

@Composable
fun uiDangerButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = UiTokens.SupportError,
    contentColor = UiTokens.TextOnColor,
    disabledContainerColor = UiTokens.Layer02,
    disabledContentColor = UiTokens.TextPlaceholder
)

@Composable
fun uiOutlinedButtonColors(): ButtonColors = ButtonDefaults.outlinedButtonColors(
    containerColor = Color.Transparent,
    contentColor = UiTokens.TextPrimary,
    disabledContentColor = UiTokens.TextPlaceholder
)

fun uiOutlinedButtonBorder(): BorderStroke = BorderStroke(
    width = UiTokens.BorderWidth,
    color = UiTokens.BorderStrong
)

@Composable
fun uiSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = UiTokens.TextOnColor,
    checkedTrackColor = UiTokens.Interactive,
    checkedBorderColor = UiTokens.Interactive,
    uncheckedThumbColor = UiTokens.TextSecondary,
    uncheckedTrackColor = UiTokens.Layer02,
    uncheckedBorderColor = UiTokens.BorderStrong
)

@Composable
fun uiCardColors(
    containerColor: Color = UiTokens.Layer01
): CardColors = CardDefaults.cardColors(
    containerColor = containerColor,
    contentColor = UiTokens.TextPrimary
)

fun uiBorderStroke(
    color: Color = UiTokens.BorderSubtle,
    width: Dp = UiTokens.BorderWidth
): BorderStroke = BorderStroke(width = width, color = color)

@Composable
fun UiDivider(
    modifier: Modifier = Modifier,
    color: Color = UiTokens.BorderSubtle
) {
    HorizontalDivider(
        modifier = modifier,
        thickness = UiTokens.BorderWidth,
        color = color
    )
}

@Composable
fun UiBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = UiTokens.Layer02,
    contentColor: Color = UiTokens.TextPrimary,
    borderColor: Color = UiTokens.BorderSubtle
) {
    Box(
        modifier = modifier
            .background(containerColor, RectangleShape)
            .border(UiTokens.BorderWidth, borderColor, RectangleShape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = UiMonoStyle,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun UiModalDragHandle() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(32.dp)
                .height(2.dp)
                .background(UiTokens.BorderStrong, RectangleShape)
        )
    }
}

@Composable
fun UiSectionEyebrow(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = UiTokens.TextSecondary
) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * In-window overlay host so all sheets and picker menus render inside the
 * single Activity window (zero separate Dialog windows, zero inset jumps).
 */
class UiOverlayHostState {
    internal val entries = mutableStateListOf<Pair<Any, @Composable () -> Unit>>()

    fun show(id: Any, content: @Composable () -> Unit) {
        val index = entries.indexOfFirst { it.first == id }
        if (index >= 0) {
            entries[index] = id to content
        } else {
            entries.add(id to content)
        }
    }

    fun dismiss(id: Any) {
        entries.removeAll { it.first == id }
    }
}

val LocalUiOverlayHost = staticCompositionLocalOf<UiOverlayHostState?> { null }

@Composable
fun UiOverlayHost(content: @Composable () -> Unit) {
    val hostState = remember { UiOverlayHostState() }
    CompositionLocalProvider(LocalUiOverlayHost provides hostState) {
        Box(modifier = Modifier.fillMaxSize()) {
            content()
            hostState.entries.forEach { (id, overlay) ->
                key(id) {
                    overlay()
                }
            }
        }
    }
}

/**
 * Full-screen in-window bottom sheet overlay with a single, non-doubling
 * `WindowInsets.navigationBars.union(WindowInsets.ime)` padding inside the
 * sheet background so it sits flush behind the nav bar when the keyboard is
 * closed and lifts cleanly above the keyboard when open.
 */
@Composable
fun UiSheetOverlay(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(enabled = true, onBack = onDismiss)
    val scrimInteraction = remember { MutableInteractionSource() }
    val sheetInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                onClick = onDismiss
            )
    ) {
        Column(
            modifier = modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 24.dp)
                .background(UiTokens.Layer01, RectangleShape)
                .clickable(
                    interactionSource = sheetInteraction,
                    indication = null,
                    onClick = {}
                )
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        ) {
            UiDivider()
            UiModalDragHandle()
            content()
        }
    }
}

/**
 * Sharp bottom picker sheet rendered in-window via [UiOverlayHost]
 * (or inline when no host is present, e.g. in previews).
 */
@Composable
fun UiBottomPickerSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val host = LocalUiOverlayHost.current
    val overlayId = remember { Any() }
    val currentTitle by rememberUpdatedState(title)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentContent by rememberUpdatedState(content)

    val sheetBody: @Composable () -> Unit = {
        UiSheetOverlay(onDismiss = { currentOnDismiss() }) {
            if (currentTitle.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = currentTitle.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = UiTokens.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { currentOnDismiss() }, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = UiTokens.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                UiDivider()
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                content = { currentContent() }
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    if (host != null) {
        DisposableEffect(host, overlayId) {
            host.show(overlayId, sheetBody)
            onDispose { host.dismiss(overlayId) }
        }
    } else {
        sheetBody()
    }
}

/**
 * Uniform 36.dp sharp Ui toggle pill (replaces Material 3 FilterChip so there is zero
 * vertical touch-target offset and identical height to UiDropdownPill / UiQuickPropertyPill).
 */
@Composable
fun UiTogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bgColor = if (selected) UiTokens.InfoSurface else UiTokens.Layer02
    val borderColor = if (selected) UiTokens.Interactive else UiTokens.BorderSubtle

    Row(
        modifier = modifier
            .height(36.dp)
            .background(bgColor, RectangleShape)
            .border(UiTokens.BorderWidth, borderColor, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingContent != null) {
            leadingContent()
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) UiTokens.TextPrimary else UiTokens.TextSecondary,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp)
        )
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/**
 * Compact 36.dp selector trigger ("pill selector") with sharp 0.dp corners,
 * 1.dp border, and a bottom picker sheet that slides up from the bottom / keyboard.
 */
@Composable
fun UiDropdownPill(
    label: String,
    value: String,
    isActive: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val bgColor = if (isActive) UiTokens.InfoSurface else UiTokens.Layer02
    val borderColor = if (isActive || expanded) UiTokens.Interactive else UiTokens.BorderSubtle

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .background(bgColor, RectangleShape)
                .border(UiTokens.BorderWidth, borderColor, RectangleShape)
                .clickable { expanded = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingContent != null) {
                leadingContent()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (label.isNotBlank()) {
                    Text(
                        text = "$label: ",
                        style = MaterialTheme.typography.labelMedium,
                        color = UiTokens.TextSecondary,
                        maxLines = 1
                    )
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    color = UiTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp)
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = UiTokens.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }

    if (expanded) {
        UiBottomPickerSheet(
            title = label.ifBlank { "Select Option" },
            onDismiss = { expanded = false }
        ) {
            menuContent { expanded = false }
        }
    }
}

@Composable
fun UiDropdownMenuItem(
    text: String,
    selected: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingCount: Int? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) UiTokens.InfoSurface else Color.Transparent, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (leadingContent != null) {
            leadingContent()
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) UiTokens.InteractiveOnDark else UiTokens.TextPrimary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailingCount != null) {
            Text(
                text = trailingCount.toString(),
                style = UiMonoStyle,
                color = UiTokens.TextSecondary
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = UiTokens.InteractiveOnDark,
                modifier = Modifier.size(16.dp)
            )
        }
    }
    UiDivider()
}

/**
 * TaskUtil-style compact 36.dp property pill:
 * - When [isDefault] is true, displays `+ <defaultLabel>` (e.g. `+ To Do`, `+ Priority`, `+ Due`) with subtle styling.
 * - When [isDefault] is false, displays ONLY [activeValue] (no prefix label) with highlighted Ui active border/fill.
 * - Opens a bottom picker sheet from the bottom of the screen (or above keyboard).
 */
@Composable
fun UiQuickPropertyPill(
    defaultLabel: String,
    activeValue: String,
    isDefault: Boolean,
    showPlusOnDefault: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    showChevronWhenActive: Boolean = true,
    expandedOverride: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit
) {
    var internalExpanded by remember { mutableStateOf(false) }
    val isExpanded = expandedOverride ?: internalExpanded
    val setExpanded: (Boolean) -> Unit = { value ->
        if (onExpandedChange != null) onExpandedChange(value) else internalExpanded = value
    }
    val bgColor = if (!isDefault) UiTokens.InfoSurface else UiTokens.Layer02
    val borderColor = if (!isDefault || isExpanded) UiTokens.Interactive else UiTokens.BorderSubtle

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .background(bgColor, RectangleShape)
                .border(UiTokens.BorderWidth, borderColor, RectangleShape)
                .clickable { setExpanded(true) }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isDefault) {
                if (showPlusOnDefault) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = UiTokens.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = defaultLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = UiTokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp)
                )
                if (!showPlusOnDefault) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = UiTokens.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            } else {
                if (leadingContent != null) {
                    leadingContent()
                }
                Text(
                    text = activeValue,
                    style = MaterialTheme.typography.labelLarge,
                    color = UiTokens.TextPrimary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp)
                )
                if (showChevronWhenActive) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = UiTokens.InteractiveOnDark,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }

    if (isExpanded) {
        UiBottomPickerSheet(
            title = defaultLabel,
            onDismiss = { setExpanded(false) }
        ) {
            menuContent { setExpanded(false) }
        }
    }
}

@Composable
fun UiProjectDropdownPill(
    selectedProject: String?,
    projects: List<ProjectItem>,
    projectSummaries: List<MetadataBucket> = emptyList(),
    allowClear: Boolean = true,
    emptyLabel: String = "None",
    label: String = "Project",
    compactDefault: Boolean = false,
    modifier: Modifier = Modifier,
    onSelect: (String?) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val summaryMap = remember(projectSummaries) {
        projectSummaries.associateBy { it.name.lowercase() }
    }
    val selectedColor = remember(selectedProject, projects, projectSummaries) {
        projects.firstOrNull { it.name.equals(selectedProject, ignoreCase = true) }?.colorHex
            ?: summaryMap[selectedProject?.lowercase().orEmpty()]?.colorHex
    }
    val selectedIcon = remember(selectedProject, projects, projectSummaries) {
        summaryMap[selectedProject?.lowercase().orEmpty()]?.icon
            ?: projects.firstOrNull { it.name.equals(selectedProject, ignoreCase = true) }?.icon
    }
    val sortedProjects = remember(projects, projectSummaries) {
        data class ProjEntry(val name: String, val colorHex: String?, val icon: String?, val count: Int)
        val fromProjects = projects.map { p ->
            val bucket = summaryMap[p.name.lowercase()]
            val count = bucket?.let { it.openCount + it.completedCount } ?: 0
            ProjEntry(p.name, p.colorHex ?: bucket?.colorHex, bucket?.icon ?: p.icon, count)
        }
        val knownNames = projects.map { it.name.lowercase() }.toSet()
        val extraFromSummaries = projectSummaries
            .filter { it.name.lowercase() !in knownNames }
            .map { ProjEntry(it.name, it.colorHex, it.icon, it.openCount + it.completedCount) }
        (fromProjects + extraFromSummaries).sortedWith(
            compareByDescending<ProjEntry> { it.count }
                .thenBy { it.name.lowercase() }
        )
    }

    val active = !selectedProject.isNullOrBlank()
    val swatch: (@Composable () -> Unit)? = if (active) {
        {
            UiProjectIcon(
                color = parseHexColor(selectedColor),
                icon = selectedIcon,
                boxSize = 14.dp
            )
        }
    } else null

    val menuBody: @Composable ColumnScope.(() -> Unit) -> Unit = { dismiss ->
        if (sortedProjects.size > 4) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search or Query", style = MaterialTheme.typography.bodySmall) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(14.dp))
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
        }
        val q = searchQuery.trim()
        if (allowClear && q.isEmpty()) {
            UiDropdownMenuItem(
                text = if (emptyLabel == "All") "All Projects" else "No Project",
                selected = !active,
                onClick = {
                    searchQuery = ""
                    dismiss()
                    onSelect(null)
                }
            )
        }
        val filtered = if (q.isEmpty()) sortedProjects else sortedProjects.filter { it.name.contains(q, ignoreCase = true) }
        filtered.forEach { entry ->
            val isSel = selectedProject.equals(entry.name, ignoreCase = true)
            UiDropdownMenuItem(
                text = entry.name,
                selected = isSel,
                leadingContent = {
                    UiProjectIcon(
                        color = parseHexColor(entry.colorHex),
                        icon = entry.icon,
                        boxSize = 16.dp
                    )
                },
                trailingCount = entry.count.takeIf { it > 0 },
                onClick = {
                    searchQuery = ""
                    dismiss()
                    onSelect(entry.name)
                }
            )
        }
    }

    if (compactDefault) {
        UiQuickPropertyPill(
            defaultLabel = label,
            activeValue = selectedProject.orEmpty(),
            isDefault = !active,
            leadingContent = swatch,
            modifier = modifier,
            menuContent = menuBody
        )
    } else {
        UiDropdownPill(
            label = label,
            value = selectedProject?.takeIf { it.isNotBlank() } ?: emptyLabel,
            isActive = active,
            leadingContent = swatch,
            modifier = modifier,
            menuContent = menuBody
        )
    }
}

/**
 * Sharp 0.dp bottom navigation bar (replaces Material 3 NavigationBarItem
 * so there are zero rounded pill indicators).
 */
data class UiNavItem<T>(
    val key: T,
    val label: String,
    val icon: ImageVector
)

@Composable
fun <T> UiBottomNavBar(
    items: List<UiNavItem<T>>,
    selectedKey: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = UiTokens.Layer01,
        contentColor = UiTokens.TextPrimary,
        shape = RectangleShape,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            UiDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
            ) {
                items.forEachIndexed { index, item ->
                    val selected = item.key == selectedKey
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(
                                if (selected) UiTokens.Layer02 else UiTokens.Layer01,
                                RectangleShape
                            )
                            .clickable { onSelect(item.key) }
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(UiTokens.Interactive)
                                    .align(Alignment.TopCenter)
                            )
                        }
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = if (selected) UiTokens.InteractiveOnDark else UiTokens.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) UiTokens.TextPrimary else UiTokens.TextSecondary
                            )
                        }
                        if (index < items.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .width(UiTokens.BorderWidth)
                                    .fillMaxHeight()
                                    .background(UiTokens.BorderSubtle)
                                    .align(Alignment.CenterEnd)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sharp 0.dp Ui quiet tab bar (replaces M3 SegmentedButton).
 */
@Composable
fun <T> UiQuietTabBar(
    tabs: List<Pair<T, String>>,
    selectedTab: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .background(UiTokens.Layer01, RectangleShape)
            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
    ) {
        tabs.forEachIndexed { idx, (key, label) ->
            val selected = key == selectedTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(if (selected) UiTokens.InfoSurface else UiTokens.Layer01, RectangleShape)
                    .clickable { onSelect(key) },
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(UiTokens.Interactive)
                            .align(Alignment.BottomCenter)
                    )
                }
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) UiTokens.TextPrimary else UiTokens.TextSecondary,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            if (idx < tabs.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(UiTokens.BorderWidth)
                        .fillMaxHeight()
                        .background(UiTokens.BorderSubtle)
                )
            }
        }
    }
}

/**
 * Boxed section container (matching TaskUtil's task_detail_v2 boxed groups)
 * in strict Gray 100 flat style.
 */
@Composable
fun UiBoxSection(
    title: String? = null,
    collapsible: Boolean = false,
    initiallyExpanded: Boolean = true,
    headerTrailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(UiTokens.Background, RectangleShape)
            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (title != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (collapsible) Modifier.clickable { expanded = !expanded } else Modifier
                    ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UiSectionEyebrow(text = title, modifier = Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (headerTrailing != null) {
                        headerTrailing()
                    }
                    if (collapsible) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                            tint = UiTokens.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        if (!collapsible || expanded) {
            content()
        }
    }
}

@Composable
fun UiSyntaxCheatSheetDialog(
    onDismiss: () -> Unit
) {
    val entries = remember {
        listOf(
            "@today / @tomorrow" to "Due date (@next-mon, @+3d, @2026-12-20)",
            "~tomorrow" to "Scheduled date (~next-week, ~2026-12-20)",
            "start:2026-12-20" to "Start date (start:today, start:tomorrow)",
            "2-4pm / 14:30 / 45m" to "Time range, time, or duration",
            "!highest !high !medium !low" to "Priority (!urgent also maps to Highest)",
            "+Project / [[Project]]" to "Assign project (+work or [[Multi Word]])",
            "#tag" to "Add tag (supports #work/sub and dots)",
            "@context" to "Add context (e.g. @desk, @errands)",
            "^2026-12-20T09:00" to "Reminder timestamp",
            "every week / every day" to "Recurrence rule (e.g. every 2 weeks)"
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = UiTokens.Layer01,
        titleContentColor = UiTokens.TextPrimary,
        textContentColor = UiTokens.TextPrimary,
        title = {
            Text(
                text = "QUICK CAPTURE SYNTAX",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                entries.forEach { (syntax, desc) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UiTokens.Background, RectangleShape)
                            .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = syntax,
                            style = UiMonoStyle,
                            color = UiTokens.InteractiveOnDark,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = UiTokens.InteractiveOnDark)
            }
        }
    )
}

/**
 * Nerd Font glyph mappings & semantic UI colors
 * for TaskPriority and TaskStatus.
 */
fun TaskPriority.nerdGlyph(): String = when (this) {
    TaskPriority.HIGHEST -> "\uF071" // nf-fa-warning
    TaskPriority.HIGH -> "\uF102"    // nf-fa-angle_double_up
    TaskPriority.MEDIUM -> "\uF106"  // nf-fa-angle_up
    TaskPriority.NONE -> "\uF068"    // nf-fa-minus
    TaskPriority.LOW -> "\uF107"     // nf-fa-angle_down
    TaskPriority.LOWEST -> "\uF103"  // nf-fa-angle_double_down
}

fun TaskPriority.uiColor(): Color = when (this) {
    TaskPriority.HIGHEST -> UiTokens.ErrorText
    TaskPriority.HIGH -> UiTokens.WarningText
    TaskPriority.MEDIUM -> UiTokens.InteractiveOnDark
    TaskPriority.NONE -> UiTokens.TextSecondary
    TaskPriority.LOW -> UiTokens.InfoText
    TaskPriority.LOWEST -> UiTokens.TextPlaceholder
}

@Composable
fun UiPriorityIcon(
    priority: TaskPriority,
    modifier: Modifier = Modifier
) {
    Text(
        text = priority.nerdGlyph(),
        style = UiNerdIconStyle,
        color = priority.uiColor(),
        modifier = modifier
    )
}

fun TaskStatus.nerdGlyph(): String = when (this) {
    TaskStatus.TODO -> ""
    TaskStatus.IN_PROGRESS -> "\uF04B" // nf-fa-play
    TaskStatus.PLANNED -> "\uF073"     // nf-fa-calendar
    TaskStatus.ON_HOLD -> "\uF04C"     // nf-fa-pause
    TaskStatus.READY -> "\uF0E7"       // nf-fa-bolt
    TaskStatus.BLOCKED -> "\uF05E"     // nf-fa-ban
    TaskStatus.DEFERRED -> "\uF017"    // nf-fa-clock_o
    TaskStatus.SOMEDAY -> "\uF128"     // nf-fa-question
    TaskStatus.DONE -> "\uF00C"        // nf-fa-check
    TaskStatus.CANCELLED -> "\uF00D"   // nf-fa-times
}

fun TaskStatus.uiBorderColor(isOverdue: Boolean = false): Color = when {
    this == TaskStatus.DONE -> UiTokens.SupportSuccess
    this == TaskStatus.CANCELLED -> UiTokens.BorderSubtle
    this == TaskStatus.BLOCKED -> UiTokens.SupportError
    this == TaskStatus.ON_HOLD -> UiTokens.SupportWarning
    this == TaskStatus.IN_PROGRESS || this == TaskStatus.READY -> UiTokens.InteractiveOnDark
    this == TaskStatus.PLANNED -> UiTokens.InfoText
    isOverdue -> UiTokens.ErrorText
    else -> UiTokens.BorderStrong
}

fun TaskStatus.uiContainerColor(): Color = when (this) {
    TaskStatus.DONE -> UiTokens.SuccessSurface
    TaskStatus.CANCELLED -> UiTokens.Layer02
    TaskStatus.BLOCKED -> UiTokens.ErrorSurface
    TaskStatus.ON_HOLD -> UiTokens.WarningSurface
    TaskStatus.IN_PROGRESS, TaskStatus.READY, TaskStatus.PLANNED -> UiTokens.InfoSurface
    else -> Color.Transparent
}

fun TaskStatus.uiGlyphColor(isOverdue: Boolean = false): Color = when {
    this == TaskStatus.DONE -> UiTokens.SuccessText
    this == TaskStatus.CANCELLED -> UiTokens.TextPlaceholder
    this == TaskStatus.BLOCKED -> UiTokens.ErrorText
    this == TaskStatus.ON_HOLD -> UiTokens.WarningText
    this == TaskStatus.IN_PROGRESS || this == TaskStatus.READY -> UiTokens.InteractiveOnDark
    this == TaskStatus.PLANNED -> UiTokens.InfoText
    isOverdue -> UiTokens.ErrorText
    else -> UiTokens.TextSecondary
}

/**
 * Primary UI statuses exposed in status pickers. Legacy statuses remain
 * readable and preserved when already set on a task.
 */
val PrimaryUiStatuses: List<TaskStatus> = listOf(
    TaskStatus.TODO,
    TaskStatus.IN_PROGRESS,
    TaskStatus.ON_HOLD,
    TaskStatus.DONE,
    TaskStatus.CANCELLED
)

val PrimaryOpenUiStatuses: List<TaskStatus> = listOf(
    TaskStatus.TODO,
    TaskStatus.IN_PROGRESS,
    TaskStatus.ON_HOLD
)

fun uiStatusOptionsFor(current: TaskStatus, includeTerminal: Boolean = true): List<TaskStatus> {
    val base = if (includeTerminal) PrimaryUiStatuses else PrimaryOpenUiStatuses
    return if (current in base) base else base + current
}

data class ProjectIconPreset(val glyph: String, val label: String)

val ProjectIconPresets: List<ProjectIconPreset> = listOf(
    ProjectIconPreset("\uF07B", "Folder"),
    ProjectIconPreset("\uF0B1", "Work"),
    ProjectIconPreset("\uF015", "Home"),
    ProjectIconPreset("\uF19D", "Study"),
    ProjectIconPreset("\uF121", "Code"),
    ProjectIconPreset("\uF233", "Server"),
    ProjectIconPreset("\uF004", "Health"),
    ProjectIconPreset("\uF0D6", "Finance"),
    ProjectIconPreset("\uF07A", "Shop"),
    ProjectIconPreset("\uF072", "Travel"),
    ProjectIconPreset("\uF02D", "Book"),
    ProjectIconPreset("\uF005", "Star"),
    ProjectIconPreset("\uF135", "Launch"),
    ProjectIconPreset("\uF0AD", "Tools"),
    ProjectIconPreset("\uF001", "Media"),
    ProjectIconPreset("\uF0C0", "Team")
)

/**
 * Sharp 0.dp square project icon styled like UiTaskStatusBox.
 */
@Composable
fun UiProjectIcon(
    color: Color,
    icon: String? = null,
    boxSize: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val fontSize = (boxSize.value * 0.58f).sp
    val glyph = icon?.takeIf { it.isNotBlank() } ?: "\uF07B"
    Box(
        modifier = modifier
            .size(boxSize)
            .background(color.copy(alpha = 0.16f), RectangleShape)
            .border(1.5.dp, color, RectangleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            style = UiNerdIconStyle.copy(fontSize = fontSize, lineHeight = fontSize),
            color = color
        )
    }
}

val ProjectColorPresets: List<Pair<String, String>> = listOf(
    "#0F62FE" to "Blue",
    "#A855F7" to "Purple",
    "#EC4899" to "Pink",
    "#DA1E28" to "Red",
    "#F97316" to "Orange",
    "#F1C21B" to "Amber",
    "#24A148" to "Green",
    "#14B8A6" to "Teal",
    "#8D8D8D" to "Slate"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UiProjectSettingsSheet(
    projectName: String,
    currentColorHex: String?,
    currentIcon: String?,
    onDismiss: () -> Unit,
    onSave: (colorHex: String?, icon: String?) -> Unit
) {
    var selectedColor by remember(projectName, currentColorHex) { mutableStateOf(currentColorHex) }
    var selectedIcon by remember(projectName, currentIcon) { mutableStateOf(currentIcon) }
    var customInput by remember(projectName, currentIcon) { mutableStateOf(currentIcon.orEmpty()) }
    val previewColor = parseHexColor(selectedColor)

    UiBottomPickerSheet(
        title = "Project Settings · $projectName",
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(UiTokens.Background, RectangleShape)
                    .border(UiTokens.BorderWidth, UiTokens.BorderSubtle, RectangleShape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UiProjectIcon(
                    color = previewColor,
                    icon = selectedIcon,
                    boxSize = 24.dp
                )
                Text(
                    text = projectName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = UiTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            UiSectionEyebrow("Color")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProjectColorPresets.forEach { (hex, label) ->
                    val swatchColor = parseHexColor(hex)
                    val isSelected = selectedColor.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(swatchColor, RectangleShape)
                            .border(
                                if (isSelected) 2.dp else UiTokens.BorderWidth,
                                if (isSelected) UiTokens.BorderInverse else UiTokens.BorderSubtle,
                                RectangleShape
                            )
                            .clickable { selectedColor = hex },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = label,
                                tint = UiTokens.TextOnColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .background(if (selectedColor.isNullOrBlank()) UiTokens.InfoSurface else UiTokens.Layer02, RectangleShape)
                        .border(
                            UiTokens.BorderWidth,
                            if (selectedColor.isNullOrBlank()) UiTokens.Interactive else UiTokens.BorderSubtle,
                            RectangleShape
                        )
                        .clickable { selectedColor = null }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Default",
                        style = MaterialTheme.typography.labelMedium,
                        color = UiTokens.TextPrimary
                    )
                }
            }

            UiDivider()

            UiSectionEyebrow("Icon")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProjectIconPresets.forEach { preset ->
                    val isSelected = (selectedIcon.isNullOrBlank() && preset.glyph == "\uF07B") ||
                        selectedIcon == preset.glyph
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .background(if (isSelected) UiTokens.InfoSurface else UiTokens.Layer02, RectangleShape)
                            .border(
                                UiTokens.BorderWidth,
                                if (isSelected) UiTokens.Interactive else UiTokens.BorderSubtle,
                                RectangleShape
                            )
                            .clickable {
                                val next = if (preset.glyph == "\uF07B") null else preset.glyph
                                selectedIcon = next
                                customInput = next.orEmpty()
                            }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        UiProjectIcon(
                            color = previewColor,
                            icon = preset.glyph,
                            boxSize = 18.dp
                        )
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = UiTokens.TextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

            OutlinedTextField(
                value = customInput,
                onValueChange = { raw ->
                    val trimmed = raw.take(4)
                    customInput = trimmed
                    selectedIcon = trimmed.trim().takeIf { it.isNotEmpty() }
                },
                label = { Text("Custom emoji or symbol") },
                singleLine = true,
                shape = RectangleShape,
                colors = uiTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onDismiss,
                    shape = RectangleShape,
                    colors = uiOutlinedButtonColors(),
                    border = uiOutlinedButtonBorder(),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Text("Cancel")
                }
                androidx.compose.material3.Button(
                    onClick = {
                        onSave(
                            selectedColor?.trim()?.takeIf { it.isNotEmpty() },
                            selectedIcon?.trim()?.takeIf { it.isNotEmpty() }
                        )
                        onDismiss()
                    },
                    shape = RectangleShape,
                    colors = uiPrimaryButtonColors(),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Text("Save")
                }
            }
        }
    }
}

/**
 * Crisp 0.dp SQUARE task status box (replaces circular radio buttons).
 * When [onStatusChange] is provided, tapping opens the Ui bottom status picker sheet.
 */
@Composable
fun UiTaskStatusBox(
    status: TaskStatus,
    isOverdue: Boolean = false,
    boxSize: Dp = 18.dp,
    touchTargetSize: Dp = 28.dp,
    onStatusChange: ((TaskStatus) -> Unit)? = null
) {
    var showMenu by remember { mutableStateOf(false) }

    val innerBox: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .size(boxSize)
                .background(status.uiContainerColor(), RectangleShape)
                .border(1.5.dp, status.uiBorderColor(isOverdue), RectangleShape),
            contentAlignment = Alignment.Center
        ) {
            val glyph = status.nerdGlyph()
            if (glyph.isNotEmpty()) {
                Text(
                    text = glyph,
                    style = UiNerdIconStyle.copy(fontSize = 10.sp, lineHeight = 10.sp),
                    color = status.uiGlyphColor(isOverdue)
                )
            }
        }
    }

    if (onStatusChange != null) {
        Box(
            modifier = Modifier
                .size(touchTargetSize)
                .clickable { showMenu = true },
            contentAlignment = Alignment.Center
        ) {
            innerBox()
        }
    } else {
        innerBox()
    }

    if (showMenu && onStatusChange != null) {
        UiBottomPickerSheet(
            title = "Change Status",
            onDismiss = { showMenu = false }
        ) {
            uiStatusOptionsFor(status, includeTerminal = true).forEach { candidate ->
                UiDropdownMenuItem(
                    text = candidate.displayName,
                    selected = candidate == status,
                    leadingContent = {
                        UiTaskStatusBox(
                            status = candidate,
                            boxSize = 16.dp,
                            onStatusChange = null
                        )
                    }
                ) {
                    showMenu = false
                    onStatusChange(candidate)
                }
            }
        }
    }
}
