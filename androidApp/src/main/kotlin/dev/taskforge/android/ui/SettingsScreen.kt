package dev.taskforge.android.ui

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
import dev.taskforge.android.calendar.GoogleCalendarSyncManager
import dev.taskforge.android.notifications.NotificationHelper
import dev.taskforge.android.notifications.ReminderScheduler
import dev.taskforge.android.storage.AndroidVaultStorageFactory

@Composable
fun SettingsScreen(
    state: TaskForgeUiState,
    onPickVault: () -> Unit,
    onRescanNow: () -> Unit,
    onInitializeVaultSettings: () -> Unit,
    onSetDirectVaultPath: (String?) -> Unit,
    onSetPreferDirectAccess: (Boolean) -> Unit,
    onUpdateDefaultCapture: (Boolean, String) -> Unit,
    onUpdateNotifications: (Boolean) -> Unit,
    onUpdateDailyBriefing: (Boolean) -> Unit,
    onSendTestReminder: () -> Unit = {},
    onRefreshCalendars: () -> Unit,
    onConfigureGoogleCalendarSync: (Boolean, Long?, String?, Boolean) -> Unit,
    onSyncGoogleCalendarNow: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasNotifPerm by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    var canExactAlarms by remember { mutableStateOf(ReminderScheduler.canScheduleExactAlarms(context)) }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPerm = NotificationHelper.hasNotificationPermission(context)
                canExactAlarms = ReminderScheduler.canScheduleExactAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
        if (readOk && writeOk) {
            onRefreshCalendars()
            onConfigureGoogleCalendarSync(
                true,
                state.preferences.selectedGoogleCalendarId,
                state.preferences.selectedGoogleCalendarName,
                state.preferences.removeCompletedFromCalendar
            )
        }
    }

    val hasAllFiles = AndroidVaultStorageFactory.hasAllFilesAccess()
    val hasCalPerms = GoogleCalendarSyncManager.hasCalendarPermissions(context)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CarbonTokens.Background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "VAULT & SYNC",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = CarbonTokens.TextPrimary
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            border = carbonBorderStroke(),
            colors = carbonCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (state.hasVaultConnected) "Vault Connected" else "No Vault Selected",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = CarbonTokens.TextPrimary
                )
                Text(
                    text = "Storage Mode: ${AndroidVaultStorageFactory.describeStorageMode(state.preferences)}",
                    style = CarbonMonoStyle,
                    color = CarbonTokens.InteractiveOnDark
                )
                Text(
                    text = AndroidVaultStorageFactory.resolveDirectPath(state.preferences)
                        ?: state.preferences.vaultTreeUri
                        ?: "Choose your Syncthing MyVault folder",
                    style = MaterialTheme.typography.bodySmall,
                    color = CarbonTokens.TextSecondary
                )
                val yamlCount = state.allTasks.count { it.isYaml }
                val inlineCount = state.allTasks.count { it.isInline }
                Text(
                    text = "${state.scannedFiles} files • $yamlCount YAML tasks • $inlineCount inline tasks • ${state.projects.size} projects",
                    style = CarbonMonoStyle,
                    color = CarbonTokens.TextPrimary
                )
                Text(
                    text = "Dialect: ${state.dialect.presetName} (taskutil/Settings=${if (state.dialect.settingsPresentOnDisk) "present" else "auto-detected"}) • ${state.spaces.size} spaces",
                    style = CarbonMonoStyle,
                    color = CarbonTokens.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onPickVault,
                        shape = RectangleShape,
                        colors = carbonPrimaryButtonColors()
                    ) {
                        Text(if (state.hasVaultConnected) "Change Folder" else "Connect Vault")
                    }
                    if (state.hasVaultConnected) {
                        OutlinedButton(
                            onClick = onRescanNow,
                            shape = RectangleShape,
                            colors = carbonOutlinedButtonColors(),
                            border = carbonOutlinedButtonBorder()
                        ) {
                            Text("Rescan Now")
                        }
                    }
                }
                if (state.hasVaultConnected && !state.dialect.settingsPresentOnDisk) {
                    OutlinedButton(
                        onClick = onInitializeVaultSettings,
                        shape = RectangleShape,
                        colors = carbonOutlinedButtonColors(),
                        border = carbonOutlinedButtonBorder()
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
            border = carbonBorderStroke(),
            colors = carbonCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Fast Direct Storage (Syncthing)",
                    style = MaterialTheme.typography.titleMedium,
                    color = CarbonTokens.TextPrimary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Prefer Direct Filesystem Access", style = MaterialTheme.typography.bodyMedium, color = CarbonTokens.TextPrimary)
                        Text(
                            if (hasAllFiles) "All-Files Access granted" else "Grant All-Files Access to bypass slow SAF scans",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasAllFiles) CarbonTokens.SuccessText else CarbonTokens.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.preferences.preferDirectFileAccess,
                        onCheckedChange = onSetPreferDirectAccess,
                        colors = carbonSwitchColors()
                    )
                }
                if (!hasAllFiles && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    OutlinedButton(
                        shape = RectangleShape,
                        colors = carbonOutlinedButtonColors(),
                        border = carbonOutlinedButtonBorder(),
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
                    label = { Text("Direct vault path (e.g. /storage/emulated/0/Obsidian/MyVault)") },
                    singleLine = true,
                    shape = RectangleShape,
                    colors = carbonTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { onSetDirectVaultPath(directPathInput) },
                    shape = RectangleShape,
                    colors = carbonOutlinedButtonColors(),
                    border = carbonOutlinedButtonBorder()
                ) {
                    Text("Save Direct Path")
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            border = carbonBorderStroke(),
            colors = carbonCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Default Capture Target", style = MaterialTheme.typography.titleMedium, color = CarbonTokens.TextPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Write new tasks as inline Markdown (Dataview)", style = MaterialTheme.typography.bodyMedium, color = CarbonTokens.TextPrimary)
                        Text(
                            "Off = TaskNotes task files (${state.dialect.tasknotes.folder}/*.md); On = Dataview [key:: value]",
                            style = MaterialTheme.typography.bodySmall,
                            color = CarbonTokens.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.preferences.defaultCaptureInline,
                        onCheckedChange = { checked ->
                            onUpdateDefaultCapture(checked, inlineFileInput)
                        },
                        colors = carbonSwitchColors()
                    )
                }
                if (state.preferences.defaultCaptureInline) {
                    OutlinedTextField(
                        value = inlineFileInput,
                        onValueChange = { inlineFileInput = it },
                        label = { Text("Inline inbox file (relative path)") },
                        singleLine = true,
                        shape = RectangleShape,
                        colors = carbonTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = { onUpdateDefaultCapture(true, inlineFileInput) },
                        shape = RectangleShape,
                        colors = carbonOutlinedButtonColors(),
                        border = carbonOutlinedButtonBorder()
                    ) {
                        Text("Save Inbox File")
                    }
                }
            }
        }

        // Google Calendar 2-Way Sync
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            border = carbonBorderStroke(),
            colors = carbonCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Google Calendar Integration", style = MaterialTheme.typography.titleMedium, color = CarbonTokens.TextPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("2-Way Google Calendar Sync", style = MaterialTheme.typography.bodyMedium, color = CarbonTokens.TextPrimary)
                        Text(
                            "Syncs dated/timed tasks with your phone's Google Calendar via CalendarContract",
                            style = MaterialTheme.typography.bodySmall,
                            color = CarbonTokens.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.preferences.googleCalendarSyncEnabled,
                        colors = carbonSwitchColors(),
                        onCheckedChange = { enabled ->
                            if (enabled && !hasCalPerms) {
                                calendarPermLauncher.launch(
                                    arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                                )
                            } else {
                                onConfigureGoogleCalendarSync(
                                    enabled,
                                    state.preferences.selectedGoogleCalendarId,
                                    state.preferences.selectedGoogleCalendarName,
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
                            colors = carbonOutlinedButtonColors(),
                            border = carbonOutlinedButtonBorder()
                        ) {
                            Text("Load Google Calendars")
                        }
                    } else {
                        CarbonSectionEyebrow("Target Calendar")
                        state.availableCalendars.forEach { cal ->
                            val selected = state.preferences.selectedGoogleCalendarId == cal.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onConfigureGoogleCalendarSync(
                                            state.preferences.googleCalendarSyncEnabled,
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
                                        selectedColor = CarbonTokens.InteractiveOnDark,
                                        unselectedColor = CarbonTokens.BorderStrong
                                    )
                                )
                                Column(modifier = Modifier.padding(start = 6.dp)) {
                                    Text(
                                        text = if (cal.isGoogle) "${cal.displayName} (Google)" else cal.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CarbonTokens.TextPrimary
                                    )
                                    if (cal.accountName.isNotBlank()) {
                                        Text(
                                            text = cal.accountName,
                                            style = CarbonMonoStyle,
                                            color = CarbonTokens.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Remove completed tasks from calendar", style = MaterialTheme.typography.bodySmall, color = CarbonTokens.TextPrimary)
                        Switch(
                            checked = state.preferences.removeCompletedFromCalendar,
                            colors = carbonSwitchColors(),
                            onCheckedChange = { rem ->
                                onConfigureGoogleCalendarSync(
                                    state.preferences.googleCalendarSyncEnabled,
                                    state.preferences.selectedGoogleCalendarId,
                                    state.preferences.selectedGoogleCalendarName,
                                    rem
                                )
                            }
                        )
                    }

                    if (state.preferences.selectedGoogleCalendarId != null) {
                        Button(
                            onClick = onSyncGoogleCalendarNow,
                            shape = RectangleShape,
                            colors = carbonPrimaryButtonColors()
                        ) {
                            Text("Sync Google Calendar Now")
                        }
                    }
                    state.lastCalendarSyncSummary?.let { summary ->
                        Text(
                            text = summary,
                            style = CarbonMonoStyle,
                            color = CarbonTokens.SuccessText
                        )
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RectangleShape,
            border = carbonBorderStroke(),
            colors = carbonCardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Notifications", style = MaterialTheme.typography.titleMedium, color = CarbonTokens.TextPrimary)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Task Reminders", style = MaterialTheme.typography.bodyMedium, color = CarbonTokens.TextPrimary)
                        Text(
                            "Local alarms with Complete, Snooze 10m & Snooze 30m",
                            style = MaterialTheme.typography.bodySmall,
                            color = CarbonTokens.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.preferences.notificationsEnabled && hasNotifPerm,
                        colors = carbonSwitchColors(),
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
                        color = CarbonTokens.ErrorText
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
                        colors = carbonOutlinedButtonColors(),
                        border = carbonOutlinedButtonBorder(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Notification Settings")
                    }
                } else if (state.preferences.notificationsEnabled && !canExactAlarms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Text(
                        text = "Exact alarm permission not granted — reminders may be delayed",
                        style = MaterialTheme.typography.bodySmall,
                        color = CarbonTokens.WarningText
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
                        colors = carbonOutlinedButtonColors(),
                        border = carbonOutlinedButtonBorder(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Allow Exact Alarms")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Daily Morning Briefing (~08:00)", style = MaterialTheme.typography.bodyMedium, color = CarbonTokens.TextPrimary)
                    Switch(
                        checked = state.preferences.dailyBriefingEnabled,
                        onCheckedChange = onUpdateDailyBriefing,
                        colors = carbonSwitchColors()
                    )
                }

                OutlinedButton(
                    onClick = onSendTestReminder,
                    shape = RectangleShape,
                    colors = carbonOutlinedButtonColors(),
                    border = carbonOutlinedButtonBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Send Test Reminder (5s)")
                }
            }
        }

        Spacer(Modifier.height(72.dp))
    }
}
