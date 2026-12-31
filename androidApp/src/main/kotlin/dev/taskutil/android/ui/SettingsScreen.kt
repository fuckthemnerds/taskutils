package dev.taskutil.android.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.taskutil.android.calendar.CalendarSyncManager
import dev.taskutil.android.notifications.NotificationHelper
import dev.taskutil.android.notifications.ReminderScheduler
import dev.taskutil.android.storage.AndroidVaultStorageFactory

@Composable
fun SettingsScreen(
    state: TaskUtilUiState,
    onPickVault: () -> Unit,
    onRescanNow: () -> Unit,
    onInitializeVaultSettings: () -> Unit,
    onSetDirectVaultPath: (String?) -> Unit,
    onSetPreferDirectAccess: (Boolean) -> Unit,
    onUpdateDefaultCapture: (Boolean, String) -> Unit,
    onUpdateNotifications: (Boolean) -> Unit,
    onUpdateDailyBriefing: (Boolean) -> Unit,
    onSendTestReminder: () -> Unit = {},
    onSendTestDailyBriefing: () -> Unit = {},
    onRefreshCalendars: () -> Unit,
    onConfigureCalendarSync: (Boolean, Long?, String?, Boolean) -> Unit,
    onSyncCalendarNow: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasNotifPerm by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    var canExactAlarms by remember { mutableStateOf(ReminderScheduler.canScheduleExactAlarms(context)) }
    var hasCalPerms by remember { mutableStateOf(CalendarSyncManager.hasCalendarPermissions(context)) }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPerm = NotificationHelper.hasNotificationPermission(context)
                canExactAlarms = ReminderScheduler.canScheduleExactAlarms(context)
                hasCalPerms = CalendarSyncManager.hasCalendarPermissions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(hasCalPerms) {
        if (hasCalPerms && state.availableCalendars.isEmpty()) {
            onRefreshCalendars()
        }
    }

    var inlineFileInput by remember(state.preferences.defaultInlineFile) {
        mutableStateOf(state.preferences.defaultInlineFile)
    }
    var directPathInput by remember(state.preferences.vaultDirectPath, state.preferences.vaultTreeUri) {
        mutableStateOf(AndroidVaultStorageFactory.resolveDirectPath(state.preferences).orEmpty())
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = NotificationHelper.hasNotificationPermission(context)
        if (granted) {
            onUpdateNotifications(true)
        } else if (!hasNotifPerm) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                )
            }
        }
    }

    val calendarPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val readOk = grants[Manifest.permission.READ_CALENDAR] == true
        val writeOk = grants[Manifest.permission.WRITE_CALENDAR] == true
        hasCalPerms = CalendarSyncManager.hasCalendarPermissions(context)
        if (readOk && writeOk) {
            onRefreshCalendars()
            onConfigureCalendarSync(
                true,
                state.preferences.selectedCalendarId,
                state.preferences.selectedCalendarName,
                state.preferences.removeCompletedFromCalendar
            )
        }
    }

    val hasAllFiles = AndroidVaultStorageFactory.hasAllFilesAccess()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UiTokens.Background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "VAULT & SYNC",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = UiTokens.TextPrimary
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            border = uiBorderStroke(),
            colors = uiCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (state.hasVaultConnected) "Vault Connected" else "No Vault Selected",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = UiTokens.TextPrimary
                )
                Text(
                    text = "Storage Mode: ${AndroidVaultStorageFactory.describeStorageMode(state.preferences)}",
                    style = UiMonoStyle,
                    color = UiTokens.InteractiveOnDark
                )
                Text(
                    text = AndroidVaultStorageFactory.resolveDirectPath(state.preferences)
                        ?: state.preferences.vaultTreeUri
                        ?: "Choose your vault folder",
                    style = MaterialTheme.typography.bodySmall,
                    color = UiTokens.TextSecondary
                )
                val yamlCount = state.allTasks.count { it.isYaml }
                val inlineCount = state.allTasks.count { it.isInline }
                Text(
                    text = "${state.scannedFiles} files • $yamlCount YAML tasks • $inlineCount inline tasks • ${state.projects.size} projects",
                    style = UiMonoStyle,
                    color = UiTokens.TextPrimary
                )
                Text(
                    text = "Dialect: ${state.dialect.presetName} (taskutil/Settings=${if (state.dialect.settingsPresentOnDisk) "present" else "auto-detected"}) • ${state.spaces.size} spaces",
                    style = UiMonoStyle,
                    color = UiTokens.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onPickVault,
                        shape = RectangleShape,
                        colors = uiPrimaryButtonColors()
                    ) {
                        Text(if (state.hasVaultConnected) "Change Folder" else "Connect Vault")
                    }
                    if (state.hasVaultConnected) {
                        OutlinedButton(
                            onClick = onRescanNow,
                            shape = RectangleShape,
                            colors = uiOutlinedButtonColors(),
                            border = uiOutlinedButtonBorder()
                        ) {
                            Text("Rescan Now")
                        }
                    }
                }
                if (state.hasVaultConnected && !state.dialect.settingsPresentOnDisk) {
                    OutlinedButton(
                        onClick = onInitializeVaultSettings,
                        shape = RectangleShape,
                        colors = uiOutlinedButtonColors(),
                        border = uiOutlinedButtonBorder()
                    ) {
                        Text("Write taskutil/Settings/ to Vault")
                    }
                }
            }
        }

        // Fast Direct Filesystem Access
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            border = uiBorderStroke(),
            colors = uiCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Fast Direct Storage",
                    style = MaterialTheme.typography.titleMedium,
                    color = UiTokens.TextPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Prefer Direct Filesystem Access", style = MaterialTheme.typography.bodyMedium, color = UiTokens.TextPrimary)
                        Text(
                            if (hasAllFiles) "All-Files Access granted" else "Grant All-Files Access to bypass slow SAF scans",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasAllFiles) UiTokens.SuccessText else UiTokens.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.preferences.preferDirectFileAccess,
                        onCheckedChange = onSetPreferDirectAccess,
                        colors = uiSwitchColors()
                    )
                }
                if (!hasAllFiles && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    OutlinedButton(
                        shape = RectangleShape,
                        colors = uiOutlinedButtonColors(),
                        border = uiOutlinedButtonBorder(),
                        onClick = {
                            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    ) {
                        Text("Grant All-Files Access")
                    }
                }
                OutlinedTextField(
                    value = directPathInput,
                    onValueChange = { directPathInput = it },
                    label = { Text("Direct vault path (e.g. /storage/emulated/0/MyVault)") },
                    singleLine = true,
                    shape = RectangleShape,
                    colors = uiTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { onSetDirectVaultPath(directPathInput) },
                    shape = RectangleShape,
                    colors = uiOutlinedButtonColors(),
                    border = uiOutlinedButtonBorder()
                ) {
                    Text("Save Direct Path")
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            border = uiBorderStroke(),
            colors = uiCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Default Capture Target", style = MaterialTheme.typography.titleMedium, color = UiTokens.TextPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Write new tasks as inline Markdown (Bracket)", style = MaterialTheme.typography.bodyMedium, color = UiTokens.TextPrimary)
                        Text(
                            "Off = YamlNotes task files (${state.dialect.yamlNotes.folder}/*.md); On = Bracket [key:: value]",
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.preferences.defaultCaptureInline,
                        onCheckedChange = { checked ->
                            onUpdateDefaultCapture(checked, inlineFileInput)
                        },
                        colors = uiSwitchColors()
                    )
                }
                if (state.preferences.defaultCaptureInline) {
                    OutlinedTextField(
                        value = inlineFileInput,
                        onValueChange = { inlineFileInput = it },
                        label = { Text("Inline inbox file (relative path)") },
                        singleLine = true,
                        shape = RectangleShape,
                        colors = uiTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { onUpdateDefaultCapture(true, inlineFileInput) },
                        shape = RectangleShape,
                        colors = uiOutlinedButtonColors(),
                        border = uiOutlinedButtonBorder()
                    ) {
                        Text("Save Inbox File")
                    }
                }
            }
        }

        // Device calendar 2-Way Sync
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            border = uiBorderStroke(),
            colors = uiCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Calendar Sync (Google / Device)", style = MaterialTheme.typography.titleMedium, color = UiTokens.TextPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("2-Way Calendar Sync", style = MaterialTheme.typography.bodyMedium, color = UiTokens.TextPrimary)
                        Text(
                            "Syncs dated/timed tasks with Google Calendar or any device calendar via CalendarContract",
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.preferences.calendarSyncEnabled,
                        colors = uiSwitchColors(),
                        onCheckedChange = { enabled ->
                            if (enabled && !hasCalPerms) {
                                calendarPermLauncher.launch(
                                    arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                                )
                            } else {
                                onConfigureCalendarSync(
                                    enabled,
                                    state.preferences.selectedCalendarId,
                                    state.preferences.selectedCalendarName,
                                    state.preferences.removeCompletedFromCalendar
                                )
                            }
                        }
                    )
                }

                if (hasCalPerms) {
                    if (state.availableCalendars.isEmpty()) {
                        OutlinedButton(
                            onClick = onRefreshCalendars,
                            shape = RectangleShape,
                            colors = uiOutlinedButtonColors(),
                            border = uiOutlinedButtonBorder()
                        ) {
                            Text("Load Device calendars")
                        }
                    } else {
                        UiSectionEyebrow("Target Calendar")
                        state.availableCalendars.forEach { cal ->
                            val selected = state.preferences.selectedCalendarId == cal.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onConfigureCalendarSync(
                                            state.preferences.calendarSyncEnabled,
                                            cal.id,
                                            cal.displayName,
                                            state.preferences.removeCompletedFromCalendar
                                        )
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = UiTokens.InteractiveOnDark,
                                        unselectedColor = UiTokens.BorderStrong
                                    )
                                )
                                Column(modifier = Modifier.padding(start = 6.dp)) {
                                    Text(
                                        text = cal.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = UiTokens.TextPrimary
                                    )
                                    if (cal.accountName.isNotBlank()) {
                                        Text(
                                            text = cal.accountName,
                                            style = UiMonoStyle,
                                            color = UiTokens.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Remove completed tasks from calendar",
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = state.preferences.removeCompletedFromCalendar,
                            colors = uiSwitchColors(),
                            onCheckedChange = { rem ->
                                onConfigureCalendarSync(
                                    state.preferences.calendarSyncEnabled,
                                    state.preferences.selectedCalendarId,
                                    state.preferences.selectedCalendarName,
                                    rem
                                )
                            }
                        )
                    }

                    Button(
                        onClick = onSyncCalendarNow,
                        enabled = state.preferences.selectedCalendarId != null,
                        shape = RectangleShape,
                        colors = uiPrimaryButtonColors()
                    ) {
                        Text("Sync Calendar Now")
                    }
                    if (state.preferences.selectedCalendarId == null) {
                        Text(
                            text = "Select a target calendar above to sync",
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    }
                    state.lastCalendarSyncSummary?.let { summary ->
                        Text(
                            text = summary,
                            style = UiMonoStyle,
                            color = UiTokens.SuccessText
                        )
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            border = uiBorderStroke(),
            colors = uiCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Notifications", style = MaterialTheme.typography.titleMedium, color = UiTokens.TextPrimary)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Task Reminders", style = MaterialTheme.typography.bodyMedium, color = UiTokens.TextPrimary)
                        Text(
                            "Local alarms with Complete, Snooze 10m & Snooze 30m",
                            style = MaterialTheme.typography.bodySmall,
                            color = UiTokens.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.preferences.notificationsEnabled && hasNotifPerm,
                        colors = uiSwitchColors(),
                        onCheckedChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasNotificationPermission(context)) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onUpdateNotifications(enabled)
                            }
                        }
                    )
                }

                if (!hasNotifPerm) {
                    Text(
                        text = "Notification permission is blocked in Android Settings",
                        style = MaterialTheme.typography.bodySmall,
                        color = UiTokens.ErrorText
                    )
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                )
                            }
                        },
                        shape = RectangleShape,
                        colors = uiOutlinedButtonColors(),
                        border = uiOutlinedButtonBorder(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Notification Settings")
                    }
                } else if (state.preferences.notificationsEnabled && !canExactAlarms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Text(
                        text = "Exact alarm permission not granted — reminders may be delayed",
                        style = MaterialTheme.typography.bodySmall,
                        color = UiTokens.WarningText
                    )
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        },
                        shape = RectangleShape,
                        colors = uiOutlinedButtonColors(),
                        border = uiOutlinedButtonBorder(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Allow Exact Alarms")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Daily Morning Briefing (~08:00)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = UiTokens.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = state.preferences.dailyBriefingEnabled,
                        onCheckedChange = onUpdateDailyBriefing,
                        colors = uiSwitchColors()
                    )
                }

                OutlinedButton(
                    onClick = onSendTestReminder,
                    shape = RectangleShape,
                    colors = uiOutlinedButtonColors(),
                    border = uiOutlinedButtonBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Send Test Reminder (5s)")
                }

                OutlinedButton(
                    onClick = onSendTestDailyBriefing,
                    shape = RectangleShape,
                    colors = uiOutlinedButtonColors(),
                    border = uiOutlinedButtonBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Send Test Daily Briefing")
                }
            }
        }

        Spacer(Modifier.height(72.dp))
    }
}
