package dev.taskforge.android.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.taskforge.android.storage.AndroidVaultStorageFactory
import dev.taskforge.android.storage.VaultPreferences
import dev.taskforge.android.ui.CarbonTokens
import dev.taskforge.android.ui.TaskForgeTheme
import dev.taskforge.android.ui.carbonBorderStroke
import dev.taskforge.android.ui.carbonCardColors
import dev.taskforge.core.config.DefaultSpaces
import dev.taskforge.core.service.VaultTaskService
import kotlinx.coroutines.launch

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val prefsStore = VaultPreferences(this)

        setContent {
            TaskForgeTheme {
                var options by remember {
                    mutableStateOf(
                        DefaultSpaces.all().filterNot { it.hidden }.map { it.slug to "View: ${it.name}" } +
                            listOf("__all__" to "All Open Tasks")
                    )
                }
                val scope = rememberCoroutineScope()

                LaunchedEffect(Unit) {
                    val prefs = prefsStore.getSnapshot()
                    val storage = AndroidVaultStorageFactory.create(this@WidgetConfigActivity, prefs)
                    if (storage != null) {
                        val snap = runCatching { VaultTaskService(storage).refresh() }.getOrNull()
                        if (snap != null) {
                            val spaceOpts = snap.spaces.filterNot { it.hidden }.map { it.slug to "View: ${it.name}" }
                            val projOpts = snap.projects.map { "project:${it.name}" to "Project: ${it.name}" }
                            options = spaceOpts + listOf("__all__" to "All Open Tasks") + projOpts
                        }
                    }
                }

                Scaffold(
                    containerColor = CarbonTokens.Background,
                    contentColor = CarbonTokens.TextPrimary
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "SELECT VIEW OR PROJECT FOR WIDGET",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            color = CarbonTokens.TextPrimary
                        )
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(options, key = { it.first }) { (slug, label) ->
                                Card(
                                    shape = RectangleShape,
                                    border = carbonBorderStroke(),
                                    colors = carbonCardColors(),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            scope.launch {
                                                prefsStore.setWidgetSpaceSlug(appWidgetId, slug)
                                                val mgr = AppWidgetManager.getInstance(this@WidgetConfigActivity)
                                                TaskForgeWidgetProvider.updateWidget(
                                                    this@WidgetConfigActivity,
                                                    mgr,
                                                    appWidgetId
                                                )
                                                TaskForgeWidgetProvider.refreshAllWidgets(this@WidgetConfigActivity)
                                                val result = Intent().putExtra(
                                                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                                                    appWidgetId
                                                )
                                                setResult(RESULT_OK, result)
                                                finish()
                                            }
                                        }
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = CarbonTokens.TextPrimary,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
