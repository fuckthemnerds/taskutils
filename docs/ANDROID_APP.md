# Android App

The `:androidApp` module is the native companion app for TaskForge vaults. It is
a single-Activity Jetpack Compose app that reads and writes the vault through
`:core`, using either Android's Storage Access Framework or direct filesystem
access.

- Package: `dev.taskforge.android`
- App label: **TaskUtil** (`strings.xml`); the in-app top bar reads **TASKER**
- Min SDK 26, target/compile SDK 35, version `0.1.0`
- UI design system: [STYLE_GUIDE.md](STYLE_GUIDE.md)

## Source map

```text
androidApp/src/main/kotlin/dev/taskforge/android/
├── MainActivity.kt              root activity + TaskForgeApp composable
├── ShareReceiverActivity.kt     ACTION_SEND target
├── ui/
│   ├── TaskForgeViewModel.kt    state, actions, service lifecycle
│   ├── TasksScreen.kt           list, filters, bulk selection
│   ├── KanbanScreen.kt         kanban board
│   ├── ProjectsScreen.kt       projects, tags, contexts, views
│   ├── SettingsScreen.kt       vault, storage, calendar, notifications
│   ├── QuickCaptureSheet.kt    omnibar create/search sheet
│   ├── QuickCaptureSuggestions.kt  token suggestions
│   ├── TaskEditorSheet.kt      full task editor
│   ├── SpaceEditorSheet.kt     custom space editor
│   ├── DateTimePickerDialogs.kt
│   ├── CarbonComponents.kt     Carbon UI kit
│   └── Theme.kt                Carbon tokens, typography, shapes
├── storage/
│   ├── SafVaultStorageAdapter.kt
│   ├── AndroidVaultStorageFactory.kt
│   ├── VaultPreferences.kt
│   └── VaultSnapshotCache.kt
├── notifications/
│   ├── ReminderScheduler.kt
│   ├── ReminderReceiver.kt
│   ├── NotificationHelper.kt
│   ├── NotificationActionReceiver.kt
│   ├── BootCompletedReceiver.kt
│   └── VaultSyncWorker.kt
├── calendar/GoogleCalendarSyncManager.kt
├── widget/
│   ├── TaskForgeWidgetProvider.kt
│   ├── TaskForgeWidgetService.kt
│   └── WidgetConfigActivity.kt
├── tiles/QuickAddTileService.kt
└── util/ExternalAppLauncher.kt
```

## Architecture

### Activity and navigation

`MainActivity : ComponentActivity`:

- Owns `TaskForgeViewModel` via `by viewModels()`.
- Enables edge-to-edge drawing, creates notification channels, and forwards
  deep links (`intent.data`) to `viewModel.handleDeepLink` in both `onCreate`
  and `onNewIntent`.
- Sets `TaskForgeTheme { TaskForgeApp(viewModel) }`.

There is no Navigation Compose. Navigation is derived from
`TaskForgeUiState` (`activeTab`, `navDepth`, `selectedTaskIds`) with a
`BackHandler` calling `viewModel.navigateBack()`. The `TaskForgeApp` scaffold
has:

- `TopAppBar` titled "TASKER" with a rescan action
- A rectangular FAB opening Quick Capture (hidden on the Settings tab)
- `CarbonBottomNavBar` with the four tabs
- Hosts for `QuickCaptureSheet`, `TaskEditorSheet`, and `SpaceEditorSheet`
- Snackbars for `errorMessage` / `infoMessage`
- Launchers for notification permission, SAF folder picking, and lifecycle
  resume handling

Tabs (`AppTab`): `TASKS`, `PROJECTS`, `KANBAN`, `SETTINGS`.

### ViewModel

`TaskForgeViewModel(application) : AndroidViewModel` exposes one immutable
`TaskForgeUiState` as a `StateFlow`. The state carries navigation, filters,
selection, loaded data (`allTasks`, `filteredTasks`, `taskSections`,
`projects`, summaries, `spaces`, `properties`, `dialect`, quarantine status,
`kanbanColumns`, calendars, sync summary), preferences, and loading/error
messages.

Key action groups:

| Area | Actions |
|---|---|
| Vault | `onVaultSelected(uri)`, `setDirectVaultPath`, `setPreferDirectAccess`, `refreshVault`, `onAppResumed` (25 s debounce), `initializeVaultSettings` |
| Navigation | `navigateBack`, `selectTab`, `selectSpace`, `openSpaceInTasks`, `openProjectTasks`, `openProjectKanban`, `openTagTasks`, `openContextTasks` |
| Filters | `toggleQuickFilter`, `setListGroupByOverride`, `setProjectFilter`, `setTagFilter`, `setContextFilter`, `setSearchQuery`, `setIncludeCompleted`, `setKanbanGroupBy` |
| Sheets | `openQuickCapture`, `openTaskEditor`, `openSpaceEditor`, `openNewSpaceCreator`, `closeSpaceEditor` |
| Selection | `toggleTaskSelection`, `selectAllFiltered`, `clearSelection`, `bulkCompleteSelected`, `bulkUpdateSelected`, `bulkDeleteSelected` |
| Mutations | `createTask`, `addSubtask`, `updateTask`, `convertTaskFormat`, `archiveTask`, `deleteTask`, `setTaskStatus`, `toggleComplete`, `saveSpace`, `deleteSpace` |
| Settings | `updateDefaultCapture`, `updateNotifications`, `markNotificationPermissionPrompted`, `rescheduleReminders`, `sendTestReminder`, `updateDailyBriefing` |
| Calendar | `refreshAvailableCalendars`, `configureGoogleCalendarSync`, `syncGoogleCalendarNow` |
| Deep links | `handleDeepLink(uri)` |

Refresh pipeline: `service.refresh()` → optional calendar sync →
`VaultSnapshotCache.save` → reminder rescheduling → widget refresh →
`applySnapshotToState` → `recomputeDerived`.

`recomputeDerived` applies the active space (`SpaceEvaluator.evaluate`), the
search (Query DSL when the text looks like a query, otherwise substring
matching), project/tag/context/completed filters, grouping
(`SpaceEvaluator.groupTasks`), Kanban (`TaskQueryEngine.buildKanban`), and
project/tag/context summaries. DSL errors surface as `queryParseError`.

The `VaultTaskService` is rebuilt whenever the storage signature changes (tree
URI, direct path, direct-access preference, All-Files permission).

### Screens

- **Tasks** – vault placeholder, quarantine banner, bulk-selection bar, search,
  project breadcrumb, View/Group/Filter pills, collapsible grouped sections,
  and `TaskCard` rows with status box, dates, priority, recurrence/reminder
  icons, tags/contexts/properties, and inline subtasks.
- **Projects** – searchable directory of projects (progress bars and previews),
  tags, contexts, custom views, and built-in views.
- **Kanban** – group-by and project pills over a horizontal row of collapsible
  columns with quick-add and left/right task moves.
- **Settings** – vault and sync status, storage mode, fast direct storage,
  default capture target, calendar sync, and notifications/reminders.
- **Quick Capture** – the "omnibar": one composer with live NLP badges, token
  suggestions, recent/matching-task results, property pills, and Add Task.
- **Task Editor** – full editing of an existing task: title, status, priority,
  project, schedule/repeat, tags/contexts, subtasks/dependencies, custom
  properties, log entry, and external actions (open in Obsidian/Google
  Calendar, convert format).
- **Space Editor** – create/edit a custom space: name, group-by, sort, date
  window, filters, and quick-add defaults.

## Storage

### Preferences

`VaultPreferences` wraps a Preferences DataStore named `taskforge_prefs`.
`AppPreferencesState` stores:

- `vaultTreeUri`, `vaultDirectPath`, `preferDirectFileAccess`
- `defaultCaptureInline`, `defaultInlineFile`
- `notificationsEnabled`, `notificationPermissionPrompted`,
  `dailyBriefingEnabled`, `dailyBriefingHour/Minute`
- `googleCalendarSyncEnabled`, `selectedGoogleCalendarId/Name`,
  `removeCompletedFromCalendar`

Per-widget configuration (`widget_space_<appWidgetId>`) is stored in the same
DataStore.

### Storage adapter selection

`AndroidVaultStorageFactory`:

- `hasAllFilesAccess()` – `Environment.isExternalStorageManager()` on API 30+
- `tryResolveDirectPathFromTreeUri(uri)` – maps a
  `com.android.externalstorage.documents` tree URI to a filesystem path
- `hasVaultConfigured`, `resolveDirectPath`, `isUsingDirectAccess`
- `describeStorageMode` → `"Direct Filesystem (Fast)"` or `"SAF DocumentTree"`
- `create(...)` → `NioVaultStorageAdapter` for direct access, otherwise
  `SafVaultStorageAdapter`

`SafVaultStorageAdapter` uses `DocumentsContract` with cached path-to-document
ids, recursive listing that skips dot folders and root `Attachments`/
`Templates`, UTF-8 reads, `"wt"` writes with a `"rwt"` fallback, deletes, and
document creation with parent directories.

### Snapshot cache

`VaultSnapshotCache` stores a serialized `VaultSnapshot` in
`filesDir/vault_snapshot_cache_v1.json`, keyed by a storage signature. On app
start the cached snapshot renders immediately, then a fresh scan replaces it
(`connectAndRefresh(..., silent = cached != null)`).

## Notifications and reminders

`ReminderScheduler`:

- `canScheduleExactAlarms`, `scheduleAll`, `cancelForTask`, `cancelAll`,
  `scheduleSnooze` (default 1 h), `scheduleTestReminder` (5 s)
- `ensurePeriodicSync` – enqueues the 30-minute `VaultSyncWorker`
- `computeTriggerDateTime` precedence: `reminderAt` → due date+time →
  scheduled date+time → due date at 09:00 → scheduled date at 09:00
- Uses `setExactAndAllowWhileIdle` when exact alarms are allowed, otherwise
  `setAndAllowWhileIdle` with `RTC_WAKEUP`
- A just-mutated task whose trigger fell in the last minute is scheduled at
  now + 1 s

`NotificationHelper` creates two channels (`task_reminders` high importance,
`daily_briefing` default) and renders task reminders with Complete / Snooze 10m
/ Snooze 30m actions, a daily briefing (id 9001), and a missed-reminders
summary (id 9002).

Receivers:

- `ReminderReceiver` shows the reminder notification.
- `NotificationActionReceiver` handles snooze and complete (completes through
  `VaultTaskService`, syncs calendar, refreshes widgets).
- `BootCompletedReceiver` handles boot, package update, time, and timezone
  changes: refreshes the vault, reschedules reminders, ensures sync, refreshes
  widgets, and posts a missed-reminders summary after a real boot.

## Background sync

`VaultSyncWorker` is a `CoroutineWorker` enqueued every 30 minutes with
`ExistingPeriodicWorkPolicy.KEEP`. It refreshes the vault, runs calendar
sync when enabled, reschedules reminders, refreshes widgets, and posts the
daily briefing when the configured hour matches.

## Calendar sync

`GoogleCalendarSyncManager` talks to the device calendar through
`CalendarContract` (no external calendar API, no OAuth).
Permissions: `READ_CALENDAR`, `WRITE_CALENDAR`.

- Events carry a `[TaskForge:<taskKey>]` marker in their description.
- `taskKey` is the stable id, or `<relativePath>::<title>`.
- Scheduling prefers `scheduledDate` over `dueDate`.
- Completed tasks get a `✓ ` title prefix; with `removeCompleted` enabled their
  events are deleted.
- `GoogleCalendarSyncPlanner.computeActions(...)` decides per task:
  `InsertEvent`, `UpdateEvent`, `DeleteEvent`, or `PullFromCalendarToTask`.
  When the remote event changed and the task did not, the calendar wins;
  otherwise the task wins.
- Sync state is kept in `filesDir/gcal_sync_state.json`.
- `listWritableCalendars` lists calendars with contributor access or better.
- `openTaskInGoogleCalendar` opens or inserts an event for a task.

## Home-screen widget

- `TaskForgeWidgetProvider` handles updates, refresh actions, and item clicks
  (`toggle` completes the task; `open` launches the task deep link). Each
  widget stores a space slug (default `today`), or `__all__`, or
  `project:<name>`.
- `TaskForgeWidgetService` is a `RemoteViewsService` whose factory lists up to
  40 non-terminal tasks for the widget's view.
- `WidgetConfigActivity` lets the user pick a space, All Open Tasks, or a
  project when placing the widget.
- Metadata: `taskforge_widget_info.xml` (3×2 cells, 30-minute update period,
  reconfigurable).

## Share receiver, tile, shortcuts, deep links

- `ShareReceiverActivity` accepts `ACTION_SEND` (`text/plain`, `text/*`) and
  opens a reduced Quick Capture sheet with the shared text prefilled.
- `QuickAddTileService` is a quick-settings tile that opens the share receiver.
- `ExternalAppLauncher` opens a note in Obsidian via
  `obsidian://open?vault=…&file=…` and resolves the vault name from storage
  preferences.
- Static shortcuts: new task (`taskforge:///quick-add`), Today
  (`taskforge:///space/today`), search (`taskforge:///?search=true`).
- The deep-link router handles `quick-add`, `new-task`, `space/<slug>`,
  `today`, `inbox`, `kanban`, `settings`, `projects`, `project/<name>`,
  `tag/<tag>`, `context/<ctx>`, `task/<ref>` (deferred until the next refresh
  if not found), and `search`.

## Design system

`Theme.kt` defines the Gray-100 design tokens (`CarbonTokens`),
iA Writer Quattro typography (`CarbonTypography`), Blex Mono Nerd Font for
monospace metadata and glyph icons, zero-radius `CarbonShapes`, and the always
dark `TaskForgeTheme` (Material You dynamic color is intentionally disabled).
`CarbonComponents.kt` provides the shared Carbon-styled components: text field
colors, chips, buttons, switches, dividers, badges, box sections, bottom picker
sheets, dropdown pills, navigation bars, priority/status icons, and the status
checkbox.

Full specification: [STYLE_GUIDE.md](STYLE_GUIDE.md).

## Manifest and build

Permissions: `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `USE_EXACT_ALARM`,
`SCHEDULE_EXACT_ALARM` (max SDK 32), `WAKE_LOCK`, `READ_CALENDAR`,
`WRITE_CALENDAR`, `MANAGE_EXTERNAL_STORAGE`.

Components:

| Component | Type | Exported | Notes |
|---|---|---|---|
| `.MainActivity` | Activity | yes | Launcher, `taskforge` deep links, shortcuts |
| `.ShareReceiverActivity` | Activity | yes | `ACTION_SEND` text |
| `.tiles.QuickAddTileService` | Service | yes | Quick-settings tile |
| `.widget.TaskForgeWidgetProvider` | Receiver | no | App widget |
| `.widget.TaskForgeWidgetService` | Service | no | Remote views |
| `.widget.WidgetConfigActivity` | Activity | yes | Widget configuration |
| `.notifications.ReminderReceiver` | Receiver | no | Reminder alarms |
| `.notifications.NotificationActionReceiver` | Receiver | no | Notification actions |
| `.notifications.BootCompletedReceiver` | Receiver | yes | Boot/time changes |

Build: Android application plugin, Compose enabled, Java/Kotlin 17, depends on
`:core` plus Compose BOM, Material 3, lifecycle, activity-compose,
DocumentFile, DataStore, and WorkManager.

## Tests

Unit tests (`:androidApp:testDebugUnitTest`):

| File | Coverage |
|---|---|
| `UiLogicTest.kt` | Hex color parsing, overdue count, tree-URI to filesystem path mapping, reminder trigger resolution |
| `QuickCaptureSuggestionsTest.kt` | Token detection at the cursor, suggestion ranking, insertion text and cursor handling |
| `GoogleCalendarSyncPlannerTest.kt` | Insert/delete planning, pulling calendar changes back to tasks, completed-title updates vs. deletion |

There is no `androidTest` source set.
