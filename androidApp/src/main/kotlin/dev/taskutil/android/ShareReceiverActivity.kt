package dev.taskutil.android

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.taskutil.android.storage.AndroidVaultStorageFactory
import dev.taskutil.android.storage.AndroidVaultSyncHelper
import dev.taskutil.android.storage.AppPreferencesState
import dev.taskutil.android.storage.VaultPreferences
import dev.taskutil.android.storage.VaultSnapshotCache
import dev.taskutil.android.ui.QuickCaptureSheet
import dev.taskutil.android.ui.TaskUtilTheme
import dev.taskutil.android.ui.UiOverlayHost
import dev.taskutil.core.model.ProjectItem
import dev.taskutil.core.service.VaultTaskService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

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
            TaskUtilTheme {
                var prefsState by remember { mutableStateOf(AppPreferencesState()) }
                var projects by remember { mutableStateOf<List<ProjectItem>>(emptyList()) }
                var taskService by remember { mutableStateOf<VaultTaskService?>(null) }
                var loaded by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                LaunchedEffect(Unit) {
                    val prefs = prefsStore.getSnapshot()
                    prefsState = prefs
                    val storage = AndroidVaultStorageFactory.create(this@ShareReceiverActivity, prefs)
                    if (storage == null) {
                        Toast.makeText(
                            this@ShareReceiverActivity,
                            "Set up your vault in TaskUtil first",
                            Toast.LENGTH_LONG
                        ).show()
                        finish()
                        return@LaunchedEffect
                    }
                    val service = VaultTaskService(storage)
                    taskService = service
                    val sig = AndroidVaultSyncHelper.computeStorageSignature(prefs)
                    val cached = withContext(Dispatchers.IO) {
                        VaultSnapshotCache.load(this@ShareReceiverActivity, sig)
                    }
                    projects = cached?.projects ?: runCatching { service.refresh().projects }.getOrElse { emptyList() }
                    loaded = true
                }

                UiOverlayHost {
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
                                        val service = taskService
                                        if (service != null) {
                                            runCatching {
                                                val created = service.createTask(req)
                                                val snap = service.getSnapshot()
                                                AndroidVaultSyncHelper.syncAfterBackgroundChange(
                                                    this@ShareReceiverActivity,
                                                    prefsState,
                                                    service,
                                                    snap,
                                                    created.id
                                                )
                                                Toast.makeText(
                                                    this@ShareReceiverActivity,
                                                    "Task added to TaskUtil",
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
    }

    companion object {
        const val EXTRA_INITIAL_TEXT = "extra_initial_text"
    }
}
