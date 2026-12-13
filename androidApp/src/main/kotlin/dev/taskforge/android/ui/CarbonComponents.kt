package dev.taskforge.android.ui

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
import dev.taskforge.core.model.ProjectItem
import dev.taskforge.core.model.TaskPriority
import dev.taskforge.core.model.TaskStatus
import dev.taskforge.core.service.MetadataBucket

@Composable
fun carbonTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = CarbonTokens.Field,
    unfocusedContainerColor = CarbonTokens.Field,
    disabledContainerColor = CarbonTokens.Layer01,
    errorContainerColor = CarbonTokens.Field,
    focusedTextColor = CarbonTokens.TextPrimary,
    unfocusedTextColor = CarbonTokens.TextPrimary,
    disabledTextColor = CarbonTokens.TextPlaceholder,
    focusedBorderColor = CarbonTokens.Interactive,
    unfocusedBorderColor = CarbonTokens.BorderSubtle,
    errorBorderColor = CarbonTokens.SupportError,
    focusedLabelColor = CarbonTokens.InteractiveOnDark,
    unfocusedLabelColor = CarbonTokens.TextSecondary,
    focusedPlaceholderColor = CarbonTokens.TextPlaceholder,
    unfocusedPlaceholderColor = CarbonTokens.TextPlaceholder,
    focusedLeadingIconColor = CarbonTokens.InteractiveOnDark,
    unfocusedLeadingIconColor = CarbonTokens.TextSecondary,
    focusedTrailingIconColor = CarbonTokens.TextPrimary,
    unfocusedTrailingIconColor = CarbonTokens.TextSecondary,
    cursorColor = CarbonTokens.InteractiveOnDark
)

@Composable
fun carbonFilterChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    containerColor = CarbonTokens.Layer01,
    labelColor = CarbonTokens.TextSecondary,
    iconColor = CarbonTokens.TextSecondary,
    selectedContainerColor = CarbonTokens.InfoSurface,
    selectedLabelColor = CarbonTokens.TextPrimary,
    selectedLeadingIconColor = CarbonTokens.InteractiveOnDark,
    selectedTrailingIconColor = CarbonTokens.InteractiveOnDark
)

@Composable
fun carbonFilterChipBorder(selected: Boolean): BorderStroke = FilterChipDefaults.filterChipBorder(
    enabled = true,
    selected = selected,
    borderColor = CarbonTokens.BorderSubtle,
    selectedBorderColor = CarbonTokens.Interactive,
    borderWidth = CarbonTokens.BorderWidth,
    selectedBorderWidth = CarbonTokens.BorderWidth
)

@Composable
fun carbonAssistChipColors(): ChipColors = AssistChipDefaults.assistChipColors(
    containerColor = CarbonTokens.Layer01,
    labelColor = CarbonTokens.TextPrimary,
    leadingIconContentColor = CarbonTokens.InteractiveOnDark,
    trailingIconContentColor = CarbonTokens.TextSecondary
)

@Composable
fun carbonAssistChipBorder(): BorderStroke = AssistChipDefaults.assistChipBorder(
    enabled = true,
    borderColor = CarbonTokens.BorderSubtle,
    borderWidth = CarbonTokens.BorderWidth
)

@Composable
fun carbonPrimaryButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = CarbonTokens.Interactive,
    contentColor = CarbonTokens.TextOnColor,
    disabledContainerColor = CarbonTokens.Layer02,
    disabledContentColor = CarbonTokens.TextPlaceholder
)

@Composable
fun carbonDangerButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = CarbonTokens.SupportError,
    contentColor = CarbonTokens.TextOnColor,
    disabledContainerColor = CarbonTokens.Layer02,
    disabledContentColor = CarbonTokens.TextPlaceholder
)

@Composable
fun carbonOutlinedButtonColors(): ButtonColors = ButtonDefaults.outlinedButtonColors(
    containerColor = Color.Transparent,
    contentColor = CarbonTokens.TextPrimary,
    disabledContentColor = CarbonTokens.TextPlaceholder
)

fun carbonOutlinedButtonBorder(): BorderStroke = BorderStroke(
    width = CarbonTokens.BorderWidth,
    color = CarbonTokens.BorderStrong
)

@Composable
fun carbonSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = CarbonTokens.TextOnColor,
    checkedTrackColor = CarbonTokens.Interactive,
    checkedBorderColor = CarbonTokens.Interactive,
    uncheckedThumbColor = CarbonTokens.TextSecondary,
    uncheckedTrackColor = CarbonTokens.Layer02,
    uncheckedBorderColor = CarbonTokens.BorderStrong
)

@Composable
fun carbonCardColors(
    containerColor: Color = CarbonTokens.Layer01
): CardColors = CardDefaults.cardColors(
    containerColor = containerColor,
    contentColor = CarbonTokens.TextPrimary
)

fun carbonBorderStroke(
    color: Color = CarbonTokens.BorderSubtle,
    width: Dp = CarbonTokens.BorderWidth
): BorderStroke = BorderStroke(width = width, color = color)

@Composable
fun CarbonDivider(
    modifier: Modifier = Modifier,
    color: Color = CarbonTokens.BorderSubtle
) {
    HorizontalDivider(
        modifier = modifier,
        thickness = CarbonTokens.BorderWidth,
        color = color
    )
}

@Composable
fun CarbonBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = CarbonTokens.Layer02,
    contentColor: Color = CarbonTokens.TextPrimary,
    borderColor: Color = CarbonTokens.BorderSubtle
) {
    Box(
        modifier = modifier
            .background(containerColor, RectangleShape)
            .border(CarbonTokens.BorderWidth, borderColor, RectangleShape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = CarbonMonoStyle,
            color = contentColor
        )
    }
}

@Composable
fun CarbonModalDragHandle() {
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
                .background(CarbonTokens.BorderStrong, RectangleShape)
        )
    }
}

@Composable
fun CarbonSectionEyebrow(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = CarbonTokens.TextSecondary
) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = modifier
    )
}

/**
 * Sharp IBM Carbon bottom picker sheet that slides up from the bottom of the screen
 * (or directly above the soft keyboard when open) instead of a floating popup menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarbonBottomPickerSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        containerColor = CarbonTokens.Layer01,
        contentColor = CarbonTokens.TextPrimary,
        tonalElevation = 0.dp,
        dragHandle = { CarbonModalDragHandle() }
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = CarbonTokens.TextSecondary
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = CarbonTokens.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                CarbonDivider()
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
 * Uniform 36.dp sharp Carbon toggle pill (replaces Material 3 FilterChip so there is zero
 * vertical touch-target offset and identical height to CarbonDropdownPill / CarbonQuickPropertyPill).
 */
@Composable
fun CarbonTogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bgColor = if (selected) CarbonTokens.InfoSurface else CarbonTokens.Layer02
    val borderColor = if (selected) CarbonTokens.Interactive else CarbonTokens.BorderSubtle

    Row(
        modifier = modifier
            .height(36.dp)
            .background(bgColor, RectangleShape)
            .border(CarbonTokens.BorderWidth, borderColor, RectangleShape)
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
            color = if (selected) CarbonTokens.TextPrimary else CarbonTokens.TextSecondary,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1
        )
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/**
 * Compact 36.dp IBM Carbon selector trigger ("pill selector") with sharp 0.dp corners,
 * 1.dp border, and a bottom picker sheet that slides up from the bottom / keyboard.
 */
@Composable
fun CarbonDropdownPill(
    label: String,
    value: String,
    isActive: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val bgColor = if (isActive) CarbonTokens.InfoSurface else CarbonTokens.Layer02
    val borderColor = if (isActive || expanded) CarbonTokens.Interactive else CarbonTokens.BorderSubtle

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .background(bgColor, RectangleShape)
                .border(CarbonTokens.BorderWidth, borderColor, RectangleShape)
                .clickable { expanded = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingContent != null) {
                leadingContent()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                if (label.isNotBlank()) {
                    Text(
                        text = "$label: ",
                        style = MaterialTheme.typography.labelMedium,
                        color = CarbonTokens.TextSecondary,
                        maxLines = 1
                    )
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    color = CarbonTokens.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = CarbonTokens.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }

    if (expanded) {
        CarbonBottomPickerSheet(
            title = label.ifBlank { "Select Option" },
            onDismiss = { expanded = false }
        ) {
            menuContent { expanded = false }
        }
    }
}

@Composable
fun CarbonDropdownMenuItem(
    text: String,
    selected: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingCount: Int? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) CarbonTokens.InfoSurface else Color.Transparent, RectangleShape)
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
            color = if (selected) CarbonTokens.InteractiveOnDark else CarbonTokens.TextPrimary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailingCount != null) {
            Text(
                text = trailingCount.toString(),
                style = CarbonMonoStyle,
                color = CarbonTokens.TextSecondary
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = CarbonTokens.InteractiveOnDark,
                modifier = Modifier.size(16.dp)
            )
        }
    }
    CarbonDivider()
}

/**
 * TaskForge-style compact 36.dp property pill:
 * - When [isDefault] is true, displays `+ <defaultLabel>` (e.g. `+ To Do`, `+ Priority`, `+ Due`) with subtle styling.
 * - When [isDefault] is false, displays ONLY [activeValue] (no prefix label) with highlighted Carbon active border/fill.
 * - Opens a bottom picker sheet from the bottom of the screen (or above keyboard).
 */
@Composable
fun CarbonQuickPropertyPill(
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
    val bgColor = if (!isDefault) CarbonTokens.InfoSurface else CarbonTokens.Layer02
    val borderColor = if (!isDefault || expanded) CarbonTokens.Interactive else CarbonTokens.BorderSubtle

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .background(bgColor, RectangleShape)
                .border(CarbonTokens.BorderWidth, borderColor, RectangleShape)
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
                        tint = CarbonTokens.TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = defaultLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = CarbonTokens.TextSecondary,
                    maxLines = 1
                )
                if (!showPlusOnDefault) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = CarbonTokens.TextSecondary,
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
                    color = CarbonTokens.TextPrimary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showChevronWhenActive) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = CarbonTokens.InteractiveOnDark,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }

    if (expanded) {
        CarbonBottomPickerSheet(
            title = defaultLabel,
            onDismiss = { expanded = false }
        ) {
            menuContent { expanded = false }
        }
    }
}

@Composable
fun CarbonProjectDropdownPill(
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
                colors = carbonTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        val q = searchQuery.trim()
        if (allowClear && q.isEmpty()) {
            CarbonDropdownMenuItem(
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
            CarbonDropdownMenuItem(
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
        CarbonQuickPropertyPill(
            defaultLabel = label,
            activeValue = selectedProject.orEmpty(),
            isDefault = !active,
            leadingContent = swatch,
            modifier = modifier,
            menuContent = menuBody
        )
    } else {
        CarbonDropdownPill(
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
 * Sharp 0.dp IBM Carbon bottom navigation bar (replaces Material 3 NavigationBarItem
 * so there are zero rounded pill indicators).
 */
data class CarbonNavItem<T>(
    val key: T,
    val label: String,
    val icon: ImageVector
)

@Composable
fun <T> CarbonBottomNavBar(
    items: List<CarbonNavItem<T>>,
    selectedKey: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonTokens.Layer01,
        contentColor = CarbonTokens.TextPrimary,
        shape = RectangleShape,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            CarbonDivider()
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
                                if (selected) CarbonTokens.Layer02 else CarbonTokens.Layer01,
                                RectangleShape
                            )
                            .clickable { onSelect(item.key) }
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(CarbonTokens.Interactive)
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
                                tint = if (selected) CarbonTokens.InteractiveOnDark else CarbonTokens.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) CarbonTokens.TextPrimary else CarbonTokens.TextSecondary
                            )
                        }
                        if (index < items.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .width(CarbonTokens.BorderWidth)
                                    .fillMaxHeight()
                                    .background(CarbonTokens.BorderSubtle)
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
 * Sharp 0.dp Carbon quiet tab bar (replaces M3 SegmentedButton).
 */
@Composable
fun <T> CarbonQuietTabBar(
    tabs: List<Pair<T, String>>,
    selectedTab: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .background(CarbonTokens.Layer01, RectangleShape)
            .border(CarbonTokens.BorderWidth, CarbonTokens.BorderSubtle, RectangleShape)
    ) {
        tabs.forEachIndexed { idx, (key, label) ->
            val selected = key == selectedTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(if (selected) CarbonTokens.InfoSurface else CarbonTokens.Layer01, RectangleShape)
                    .clickable { onSelect(key) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(CarbonTokens.Interactive)
                            .align(Alignment.BottomCenter)
                    )
                }
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) CarbonTokens.TextPrimary else CarbonTokens.TextSecondary,
                    letterSpacing = 0.5.sp
                )
            }
            if (idx < tabs.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(CarbonTokens.BorderWidth)
                        .fillMaxHeight()
                        .background(CarbonTokens.BorderSubtle)
                )
            }
        }
    }
}

/**
 * Boxed section container (matching TaskForge's task_detail_v2 boxed groups)
 * in strict IBM Carbon Gray 100 flat style.
 */
@Composable
fun CarbonBoxSection(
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
            .background(CarbonTokens.Background, RectangleShape)
            .border(CarbonTokens.BorderWidth, CarbonTokens.BorderSubtle, RectangleShape)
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CarbonSectionEyebrow(text = title)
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
                            tint = CarbonTokens.TextSecondary,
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
fun CarbonSyntaxCheatSheetDialog(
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
        containerColor = CarbonTokens.Layer01,
        titleContentColor = CarbonTokens.TextPrimary,
        textContentColor = CarbonTokens.TextPrimary,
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
                            .background(CarbonTokens.Background, RectangleShape)
                            .border(CarbonTokens.BorderWidth, CarbonTokens.BorderSubtle, RectangleShape)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = syntax,
                            style = CarbonMonoStyle,
                            color = CarbonTokens.InteractiveOnDark,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = CarbonTokens.TextSecondary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = CarbonTokens.InteractiveOnDark)
            }
        }
    )
}

/**
 * Nerd Font (BlexMono / IBM Plex Mono Nerd Font) glyph mappings & semantic Carbon colors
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

fun TaskPriority.carbonColor(): Color = when (this) {
    TaskPriority.HIGHEST -> CarbonTokens.ErrorText
    TaskPriority.HIGH -> CarbonTokens.WarningText
    TaskPriority.MEDIUM -> CarbonTokens.InteractiveOnDark
    TaskPriority.NONE -> CarbonTokens.TextSecondary
    TaskPriority.LOW -> CarbonTokens.InfoText
    TaskPriority.LOWEST -> CarbonTokens.TextPlaceholder
}

@Composable
fun CarbonPriorityIcon(
    priority: TaskPriority,
    modifier: Modifier = Modifier
) {
    Text(
        text = priority.nerdGlyph(),
        style = CarbonNerdIconStyle,
        color = priority.carbonColor(),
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

fun TaskStatus.carbonBorderColor(isOverdue: Boolean = false): Color = when {
    this == TaskStatus.DONE -> CarbonTokens.SupportSuccess
    this == TaskStatus.CANCELLED -> CarbonTokens.BorderSubtle
    this == TaskStatus.BLOCKED -> CarbonTokens.SupportError
    this == TaskStatus.ON_HOLD -> CarbonTokens.SupportWarning
    this == TaskStatus.IN_PROGRESS || this == TaskStatus.READY -> CarbonTokens.InteractiveOnDark
    this == TaskStatus.PLANNED -> CarbonTokens.InfoText
    isOverdue -> CarbonTokens.ErrorText
    else -> CarbonTokens.BorderStrong
}

fun TaskStatus.carbonContainerColor(): Color = when (this) {
    TaskStatus.DONE -> CarbonTokens.SuccessSurface
    TaskStatus.CANCELLED -> CarbonTokens.Layer02
    TaskStatus.BLOCKED -> CarbonTokens.ErrorSurface
    TaskStatus.ON_HOLD -> CarbonTokens.WarningSurface
    TaskStatus.IN_PROGRESS, TaskStatus.READY, TaskStatus.PLANNED -> CarbonTokens.InfoSurface
    else -> Color.Transparent
}

fun TaskStatus.carbonGlyphColor(isOverdue: Boolean = false): Color = when {
    this == TaskStatus.DONE -> CarbonTokens.SuccessText
    this == TaskStatus.CANCELLED -> CarbonTokens.TextPlaceholder
    this == TaskStatus.BLOCKED -> CarbonTokens.ErrorText
    this == TaskStatus.ON_HOLD -> CarbonTokens.WarningText
    this == TaskStatus.IN_PROGRESS || this == TaskStatus.READY -> CarbonTokens.InteractiveOnDark
    this == TaskStatus.PLANNED -> CarbonTokens.InfoText
    isOverdue -> CarbonTokens.ErrorText
    else -> CarbonTokens.TextSecondary
}

/**
 * Crisp 0.dp SQUARE task status box (replaces circular radio buttons).
 * When [onStatusChange] is provided, tapping opens the Carbon bottom status picker sheet
 * to choose any TaskStatus (To Do, In Progress, Planned, On Hold, Ready, Blocked, Deferred, Someday, Done, Cancelled).
 */
@Composable
fun CarbonTaskStatusBox(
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
                .background(status.carbonContainerColor(), RectangleShape)
                .border(1.5.dp, status.carbonBorderColor(isOverdue), RectangleShape),
            contentAlignment = Alignment.Center
        ) {
            val glyph = status.nerdGlyph()
            if (glyph.isNotEmpty()) {
                Text(
                    text = glyph,
                    style = CarbonNerdIconStyle.copy(fontSize = 10.sp, lineHeight = 10.sp),
                    color = status.carbonGlyphColor(isOverdue)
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
        CarbonBottomPickerSheet(
            title = "Change Status",
            onDismiss = { showMenu = false }
        ) {
            TaskStatus.entries.forEach { candidate ->
                CarbonDropdownMenuItem(
                    text = candidate.displayName,
                    selected = candidate == status,
                    leadingContent = {
                        CarbonTaskStatusBox(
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
