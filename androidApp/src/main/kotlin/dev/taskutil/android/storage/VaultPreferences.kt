package dev.taskutil.android.storage

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "taskutil_prefs")

data class AppPreferencesState(
    val vaultTreeUri: String? = null,
    val vaultDirectPath: String? = null,
    val preferDirectFileAccess: Boolean = true,
    val defaultCaptureInline: Boolean = false,
    val defaultInlineFile: String = "taskutil/TaskUtil.md",
    val notificationsEnabled: Boolean = true,
    val notificationPermissionPrompted: Boolean = false,
    val dailyBriefingEnabled: Boolean = true,
    val dailyBriefingHour: Int = 8,
    val dailyBriefingMinute: Int = 0,
    val lastDailyBriefingDate: String? = null,
    val calendarSyncEnabled: Boolean = false,
    val selectedCalendarId: Long? = null,
    val selectedCalendarName: String? = null,
    val removeCompletedFromCalendar: Boolean = false,
    val projectIcons: Map<String, String> = emptyMap(),
    val projectColors: Map<String, String> = emptyMap()
)

class VaultPreferences(private val context: Context) {

    private object Keys {
        val VAULT_TREE_URI = stringPreferencesKey("vault_tree_uri")
        val VAULT_DIRECT_PATH = stringPreferencesKey("vault_direct_path")
        val PREFER_DIRECT_FILE_ACCESS = booleanPreferencesKey("prefer_direct_file_access")
        val DEFAULT_CAPTURE_INLINE = booleanPreferencesKey("default_capture_inline")
        val DEFAULT_INLINE_FILE = stringPreferencesKey("default_inline_file")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val NOTIFICATION_PERMISSION_PROMPTED = booleanPreferencesKey("notification_permission_prompted")
        val DAILY_BRIEFING_ENABLED = booleanPreferencesKey("daily_briefing_enabled")
        val DAILY_BRIEFING_HOUR = intPreferencesKey("daily_briefing_hour")
        val DAILY_BRIEFING_MINUTE = intPreferencesKey("daily_briefing_minute")
        val LAST_DAILY_BRIEFING_DATE = stringPreferencesKey("last_daily_briefing_date")
        val GCAL_SYNC_ENABLED = booleanPreferencesKey("google_calendar_sync_enabled")
        val SELECTED_GCAL_ID = longPreferencesKey("selected_gcal_id")
        val SELECTED_GCAL_NAME = stringPreferencesKey("selected_gcal_name")
        val REMOVE_COMPLETED_FROM_CAL = booleanPreferencesKey("remove_completed_from_calendar")
        val PROJECT_ICONS_JSON = stringPreferencesKey("project_icons_json")
        val PROJECT_COLORS_JSON = stringPreferencesKey("project_colors_json")
        fun widgetSpaceKey(appWidgetId: Int) = stringPreferencesKey("widget_space_$appWidgetId")
    }

    val stateFlow: Flow<AppPreferencesState> = context.dataStore.data.map { prefs ->
        AppPreferencesState(
            vaultTreeUri = prefs[Keys.VAULT_TREE_URI],
            vaultDirectPath = prefs[Keys.VAULT_DIRECT_PATH],
            preferDirectFileAccess = prefs[Keys.PREFER_DIRECT_FILE_ACCESS] ?: true,
            defaultCaptureInline = prefs[Keys.DEFAULT_CAPTURE_INLINE] ?: false,
            defaultInlineFile = prefs[Keys.DEFAULT_INLINE_FILE] ?: "taskutil/TaskUtil.md",
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            notificationPermissionPrompted = prefs[Keys.NOTIFICATION_PERMISSION_PROMPTED] ?: false,
            dailyBriefingEnabled = prefs[Keys.DAILY_BRIEFING_ENABLED] ?: true,
            dailyBriefingHour = prefs[Keys.DAILY_BRIEFING_HOUR] ?: 8,
            dailyBriefingMinute = prefs[Keys.DAILY_BRIEFING_MINUTE] ?: 0,
            lastDailyBriefingDate = prefs[Keys.LAST_DAILY_BRIEFING_DATE],
            calendarSyncEnabled = prefs[Keys.GCAL_SYNC_ENABLED] ?: false,
            selectedCalendarId = prefs[Keys.SELECTED_GCAL_ID],
            selectedCalendarName = prefs[Keys.SELECTED_GCAL_NAME],
            removeCompletedFromCalendar = prefs[Keys.REMOVE_COMPLETED_FROM_CAL] ?: false,
            projectIcons = prefs[Keys.PROJECT_ICONS_JSON]?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
            } ?: emptyMap(),
            projectColors = prefs[Keys.PROJECT_COLORS_JSON]?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
            } ?: emptyMap()
        )
    }

    suspend fun getSnapshot(): AppPreferencesState = stateFlow.first()

    suspend fun setVaultTreeUri(uri: Uri?, resolvedDirectPath: String? = null) {
        context.dataStore.edit { prefs ->
            if (uri == null) prefs.remove(Keys.VAULT_TREE_URI)
            else prefs[Keys.VAULT_TREE_URI] = uri.toString()
            if (resolvedDirectPath != null) {
                prefs[Keys.VAULT_DIRECT_PATH] = resolvedDirectPath
            }
        }
    }

    suspend fun setDirectVaultPath(path: String?) {
        context.dataStore.edit { prefs ->
            val cleaned = path?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned == null) prefs.remove(Keys.VAULT_DIRECT_PATH)
            else prefs[Keys.VAULT_DIRECT_PATH] = cleaned
        }
    }

    suspend fun setPreferDirectFileAccess(prefer: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PREFER_DIRECT_FILE_ACCESS] = prefer
        }
    }

    suspend fun setDefaultCaptureMode(inline: Boolean, inlineFile: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_CAPTURE_INLINE] = inline
            prefs[Keys.DEFAULT_INLINE_FILE] = inlineFile.ifBlank { "taskutil/TaskUtil.md" }
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun setNotificationPermissionPrompted(prompted: Boolean = true) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTIFICATION_PERMISSION_PROMPTED] = prompted
        }
    }

    suspend fun setDailyBriefing(enabled: Boolean, hour: Int = 8, minute: Int = 0) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DAILY_BRIEFING_ENABLED] = enabled
            prefs[Keys.DAILY_BRIEFING_HOUR] = hour
            prefs[Keys.DAILY_BRIEFING_MINUTE] = minute
        }
    }

    suspend fun setLastDailyBriefingDate(date: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_DAILY_BRIEFING_DATE] = date
        }
    }

    suspend fun claimDailyBriefingForDate(date: String): Boolean {
        var claimed = false
        context.dataStore.edit { prefs ->
            if (prefs[Keys.LAST_DAILY_BRIEFING_DATE] != date) {
                prefs[Keys.LAST_DAILY_BRIEFING_DATE] = date
                claimed = true
            }
        }
        return claimed
    }

    suspend fun setCalendarSync(
        enabled: Boolean,
        calendarId: Long?,
        calendarName: String?,
        removeCompleted: Boolean
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GCAL_SYNC_ENABLED] = enabled
            if (calendarId != null) prefs[Keys.SELECTED_GCAL_ID] = calendarId
            else prefs.remove(Keys.SELECTED_GCAL_ID)
            if (!calendarName.isNullOrBlank()) prefs[Keys.SELECTED_GCAL_NAME] = calendarName
            else prefs.remove(Keys.SELECTED_GCAL_NAME)
            prefs[Keys.REMOVE_COMPLETED_FROM_CAL] = removeCompleted
        }
    }

    suspend fun getWidgetSpaceSlug(appWidgetId: Int): String {
        return context.dataStore.data.first()[Keys.widgetSpaceKey(appWidgetId)] ?: "today"
    }

    suspend fun setWidgetSpaceSlug(appWidgetId: Int, slug: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.widgetSpaceKey(appWidgetId)] = slug
        }
    }

    suspend fun setProjectIcon(projectName: String, icon: String?) {
        val key = projectName.trim().lowercase()
        if (key.isEmpty()) return
        val cleaned = icon?.trim()?.takeIf { it.isNotEmpty() }
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.PROJECT_ICONS_JSON]?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
            }?.toMutableMap() ?: mutableMapOf()
            if (cleaned != null) {
                current[key] = cleaned
            } else {
                current.remove(key)
            }
            if (current.isEmpty()) {
                prefs.remove(Keys.PROJECT_ICONS_JSON)
            } else {
                prefs[Keys.PROJECT_ICONS_JSON] = Json.encodeToString(current)
            }
        }
    }

    suspend fun setProjectSettings(projectName: String, colorHex: String?, icon: String?) {
        val key = projectName.trim().lowercase()
        if (key.isEmpty()) return
        val cleanColor = colorHex?.trim()?.takeIf { it.isNotEmpty() }
        val cleanIcon = icon?.trim()?.takeIf { it.isNotEmpty() }
        context.dataStore.edit { prefs ->
            val colors = prefs[Keys.PROJECT_COLORS_JSON]?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
            }?.toMutableMap() ?: mutableMapOf()
            if (cleanColor != null) colors[key] = cleanColor else colors.remove(key)
            if (colors.isEmpty()) prefs.remove(Keys.PROJECT_COLORS_JSON)
            else prefs[Keys.PROJECT_COLORS_JSON] = Json.encodeToString(colors)

            val icons = prefs[Keys.PROJECT_ICONS_JSON]?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
            }?.toMutableMap() ?: mutableMapOf()
            if (cleanIcon != null) icons[key] = cleanIcon else icons.remove(key)
            if (icons.isEmpty()) prefs.remove(Keys.PROJECT_ICONS_JSON)
            else prefs[Keys.PROJECT_ICONS_JSON] = Json.encodeToString(icons)
        }
    }

    suspend fun removeWidgetConfig(appWidgetId: Int) {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.widgetSpaceKey(appWidgetId))
        }
    }
}
