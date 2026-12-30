package dev.taskutil.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
 * Sharp bottom picker sheet that slides up from the bottom of the screen
 * (or directly above the soft keyboard when open) instead of a floating popup menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UiBottomPickerSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = UiTokens.Layer01,
        contentColor = UiTokens.TextPrimary,
        tonalElevation = 0.dp,
        dragHandle = { UiModalDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            if (title.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = UiTokens.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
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
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                content = content
            )
        }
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
    modifier: Modifier = Modifier,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val bgColor = if (!isDefault) UiTokens.InfoSurface else UiTokens.Layer02
    val borderColor = if (!isDefault || expanded) UiTokens.Interactive else UiTokens.BorderSubtle

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .background(bgColor, RectangleShape)
                .border(UiTokens.BorderWidth, borderColor, RectangleShape)
                .clickable { expanded = true }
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
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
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
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = UiTokens.InteractiveOnDark,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }

    if (expanded) {
        UiBottomPickerSheet(
            title = defaultLabel,
            onDismiss = { expanded = false }
        ) {
            menuContent { expanded = false }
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
    val sortedProjects = remember(projects, projectSummaries) {
        val fromProjects = projects.map { p ->
            val bucket = summaryMap[p.name.lowercase()]
            val count = bucket?.let { it.openCount + it.completedCount } ?: 0
            Triple(p.name, p.colorHex ?: bucket?.colorHex, count)
        }
        val knownNames = projects.map { it.name.lowercase() }.toSet()
        val extraFromSummaries = projectSummaries
            .filter { it.name.lowercase() !in knownNames }
            .map { Triple(it.name, it.colorHex, it.openCount + it.completedCount) }
        (fromProjects + extraFromSummaries).sortedWith(
            compareByDescending<Triple<String, String?, Int>> { it.third }
                .thenBy { it.first.lowercase() }
        )
    }

    val active = !selectedProject.isNullOrBlank()
    val swatch: (@Composable () -> Unit)? = if (active) {
        {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(parseHexColor(selectedColor), RectangleShape)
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
        val filtered = if (q.isEmpty()) sortedProjects else sortedProjects.filter { it.first.contains(q, ignoreCase = true) }
        filtered.forEach { (name, colorHex, count) ->
            val isSel = selectedProject.equals(name, ignoreCase = true)
            UiDropdownMenuItem(
                text = name,
                selected = isSel,
                leadingContent = {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(parseHexColor(colorHex), RectangleShape)
                    )
                },
                trailingCount = count.takeIf { it > 0 },
                onClick = {
                    searchQuery = ""
                    dismiss()
                    onSelect(name)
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
 * Crisp 0.dp SQUARE task status box (replaces circular radio buttons).
 * When [onStatusChange] is provided, tapping opens the Ui bottom status picker sheet
 * to choose any TaskStatus (To Do, In Progress, Planned, On Hold, Ready, Blocked, Deferred, Someday, Done, Cancelled).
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
            TaskStatus.entries.forEach { candidate ->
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
