package dev.taskforge.android.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.taskforge.android.calendar.GoogleCalendarSyncManager
import dev.taskforge.android.notifications.NotificationHelper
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
    onRefreshCalendars: () -> Unit,
    onConfigureGoogleCalendarSync: (Boolean, Long?, String?, Boolean) -> Unit,
    onSyncGoogleCalendarNow: () -> Unit
) {
    val context = LocalContext.current
    var inlineFileInput by remember(state.preferences.defaultInlineFile) {
        mutableStateOf(state.preferences.defaultInlineFile)
    }
    var directPathInput by remember(state.preferences.vaultDirectPath, state.preferences.vaultTreeUri) {
        mutableStateOf(AndroidVaultStorageFactory.resolveDirectPath(state.preferences).orEmpty())
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        onUpdateNotifications(granted)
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
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Vault & Sync",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (state.hasVaultConnected) "Vault Connected" else "No Vault Selected",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Storage Mode: ${AndroidVaultStorageFactory.describeStorageMode(state.preferences)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = AndroidVaultStorageFactory.resolveDirectPath(state.preferences)
                        ?: state.preferences.vaultTreeUri
                        ?: "Choose your Syncthing MyVault folder",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val yamlCount = state.allTasks.count { it.isYaml }
                val inlineCount = state.allTasks.count { it.isInline }
                Text(
                    text = "${state.scannedFiles} files • $yamlCount YAML tasks • $inlineCount inline tasks • ${state.projects.size} projects",
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = "Dialect: ${state.dialect.presetName} (TaskForge/Settings=${if (state.dialect.settingsPresentOnDisk) "present" else "auto-detected"}) • ${state.spaces.size} spaces",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onPickVault) {
                        Text(if (state.hasVaultConnected) "Change Folder" else "Connect Vault")
                    }
                    if (state.hasVaultConnected) {
                        OutlinedButton(onClick = onRescanNow) {
                            Text("Rescan Now")
                        }
                    }
                }
                if (state.hasVaultConnected && !state.dialect.settingsPresentOnDisk) {
                    OutlinedButton(onClick = onInitializeVaultSettings) {
                        Text("Write TaskForge/Settings/ to Vault")
                    }
                }
            }
        }

        // Fast Direct Filesystem Access
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Fast Direct Storage (Syncthing)", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Prefer Direct Filesystem Access", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (hasAllFiles) "All-Files Access granted" else "Grant All-Files Access to bypass slow SAF scans",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.preferences.preferDirectFileAccess,
                        onCheckedChange = onSetPreferDirectAccess
                    )
                }
                if (!hasAllFiles && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    OutlinedButton(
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
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = { onSetDirectVaultPath(directPathInput) }) {
                    Text("Save Direct Path")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Default Capture Target", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Write new tasks as inline Markdown (Dataview)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Off = TaskNotes task files (${state.dialect.tasknotes.folder}/*.md); On = Dataview [key:: value]",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.preferences.defaultCaptureInline,
                        onCheckedChange = { checked ->
                            onUpdateDefaultCapture(checked, inlineFileInput)
                        }
                    )
                }
                if (state.preferences.defaultCaptureInline) {
                    OutlinedTextField(
                        value = inlineFileInput,
                        onValueChange = { inlineFileInput = it },
                        label = { Text("Inline inbox file (relative path)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = { onUpdateDefaultCapture(true, inlineFileInput) }) {
                        Text("Save Inbox File")
                    }
                }
            }
        }

        // Google Calendar 2-Way Sync
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Google Calendar Integration", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("2-Way Google Calendar Sync", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Syncs dated/timed tasks with your phone's Google Calendar via CalendarContract",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.preferences.googleCalendarSyncEnabled,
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
                        OutlinedButton(onClick = onRefreshCalendars) {
                            Text("Load Google Calendars")
                        }
                    } else {
                        Text("Target Calendar", style = MaterialTheme.typography.labelMedium)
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
                                RadioButton(selected = selected, onClick = null)
                                Column(modifier = Modifier.padding(start = 6.dp)) {
                                    Text(
                                        text = if (cal.isGoogle) "${cal.displayName} (Google)" else cal.displayName,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (cal.accountName.isNotBlank()) {
                                        Text(
                                            text = cal.accountName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        Text("Remove completed tasks from calendar", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = state.preferences.removeCompletedFromCalendar,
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
                        Button(onClick = onSyncGoogleCalendarNow) {
                            Text("Sync Google Calendar Now")
                        }
                    }
                    state.lastCalendarSyncSummary?.let { summary ->
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Notifications", style = MaterialTheme.typography.titleMedium)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Task Reminders", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Local alarms with Complete, Snooze 10m & Snooze 30m",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.preferences.notificationsEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasNotificationPermission(context)) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onUpdateNotifications(enabled)
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Daily Morning Briefing (~08:00)", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.preferences.dailyBriefingEnabled,
                        onCheckedChange = onUpdateDailyBriefing
                    )
                }
            }
        }

        Spacer(Modifier.height(72.dp))
    }
}
