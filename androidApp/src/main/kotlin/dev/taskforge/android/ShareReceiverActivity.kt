package dev.taskforge.android

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.taskforge.android.calendar.GoogleCalendarSyncManager
import dev.taskforge.android.notifications.ReminderScheduler
import dev.taskforge.android.storage.AndroidVaultStorageFactory
import dev.taskforge.android.storage.AppPreferencesState
import dev.taskforge.android.storage.VaultPreferences
import dev.taskforge.android.ui.QuickCaptureSheet
import dev.taskforge.android.ui.TaskForgeTheme
import dev.taskforge.android.widget.TaskForgeWidgetProvider
import dev.taskforge.core.model.ProjectItem
import dev.taskforge.core.service.VaultTaskService
import kotlinx.coroutines.launch

class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedSubject = intent?.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        val sharedText = intent?.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val extraInitial = intent?.getStringExtra(EXTRA_INITIAL_TEXT)?.trim().orEmpty()
        val initialText = when {
            extraInitial.isNotEmpty() -> extraInitial
            sharedSubject.isNotEmpty() && sharedText.isNotEmpty() -> "$sharedSubject — $sharedText"
            sharedText.isNotEmpty() -> sharedText
            sharedSubject.isNotEmpty() -> sharedSubject
            else -> ""
        }

        val prefsStore = VaultPreferences(this)

        setContent {
            TaskForgeTheme {
                var prefsState by remember { mutableStateOf(AppPreferencesState()) }
                var projects by remember { mutableStateOf<List<ProjectItem>>(emptyList()) }
                var loaded by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                LaunchedEffect(Unit) {
                    val prefs = prefsStore.getSnapshot()
                    prefsState = prefs
                    val storage = AndroidVaultStorageFactory.create(this@ShareReceiverActivity, prefs)
                    if (storage == null) {
                        Toast.makeText(
                            this@ShareReceiverActivity,
                            "Set up your vault in VaultFlow first",
                            Toast.LENGTH_LONG
                        ).show()
                        finish()
                        return@LaunchedEffect
                    }
                    val service = VaultTaskService(storage)
                    projects = runCatching { service.refresh().projects }.getOrElse { emptyList() }
                    loaded = true
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (loaded) {
                        QuickCaptureSheet(
                            projects = projects,
                            defaultInline = prefsState.defaultCaptureInline,
                            defaultInlineFile = prefsState.defaultInlineFile,
                            initialText = initialText,
                            onDismiss = { finish() },
                            onCreate = { req ->
                                scope.launch {
                                    val storage = AndroidVaultStorageFactory.create(this@ShareReceiverActivity, prefsState)
                                    if (storage != null) {
                                        val service = VaultTaskService(storage)
                                        runCatching {
                                            service.createTask(req)
                                            val snap = service.refresh()
                                            ReminderScheduler.scheduleAll(
                                                this@ShareReceiverActivity,
                                                snap.tasks,
                                                prefsState.notificationsEnabled
                                            )
                                            if (prefsState.googleCalendarSyncEnabled &&
                                                prefsState.selectedGoogleCalendarId != null &&
                                                GoogleCalendarSyncManager.hasCalendarPermissions(this@ShareReceiverActivity)
                                            ) {
                                                GoogleCalendarSyncManager.syncWithVault(
                                                    context = this@ShareReceiverActivity,
                                                    tasks = snap.tasks,
                                                    calendarId = prefsState.selectedGoogleCalendarId!!,
                                                    removeCompleted = prefsState.removeCompletedFromCalendar,
                                                    service = service
                                                )
                                            }
                                            TaskForgeWidgetProvider.refreshAllWidgets(this@ShareReceiverActivity)
                                            Toast.makeText(
                                                this@ShareReceiverActivity,
                                                "Task added to VaultFlow",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                this@ShareReceiverActivity,
                                                err.message ?: "Could not save task",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                    finish()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_INITIAL_TEXT = "extra_initial_text"
    }
}
