package dev.taskutil.android.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import dev.taskutil.core.model.TaskItem
import dev.taskutil.core.model.TaskMutation
import dev.taskutil.core.model.TaskStatus
import dev.taskutil.core.service.VaultTaskService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

data class DeviceCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val color: Int?,
    val isGoogle: Boolean
)

@Serializable
data class CalendarSyncRecord(
    val taskKey: String,
    val eventId: Long,
    val calendarId: Long,
    val syncedDate: String,
    val syncedTime: String? = null,
    val syncedDurationMinutes: Int? = null,
    val syncedTitle: String,
    val syncedCompleted: Boolean = false,
    val lastSyncedAtMillis: Long = 0L
)

data class CalendarRemoteEvent(
    val eventId: Long,
    val taskKey: String?,
    val title: String,
    val date: String,
    val time: String?,
    val durationMinutes: Int?,
    val allDay: Boolean
)

data class CalendarSchedule(
    val date: String,
    val time: String?,
    val durationMinutes: Int?,
    val usesScheduledField: Boolean
)

sealed class CalendarSyncAction {
    data class InsertEvent(
        val task: TaskItem,
        val taskKey: String,
        val date: String,
        val time: String?,
        val durationMinutes: Int?
    ) : CalendarSyncAction()

    data class UpdateEvent(
        val eventId: Long,
        val task: TaskItem,
        val taskKey: String,
        val date: String,
        val time: String?,
        val durationMinutes: Int?
    ) : CalendarSyncAction()

    data class DeleteEvent(
        val eventId: Long,
        val taskKey: String
    ) : CalendarSyncAction()

    data class PullFromCalendarToTask(
        val task: TaskItem,
        val taskKey: String,
        val eventId: Long,
        val newDate: String,
        val newTime: String?,
        val newDurationMinutes: Int?,
        val usesScheduledField: Boolean
    ) : CalendarSyncAction()

    data class Conflict(
        val task: TaskItem,
        val taskKey: String,
        val eventId: Long,
        val reason: String
    ) : CalendarSyncAction()
}

data class CalendarSyncReport(
    val inserted: Int = 0,
    val updated: Int = 0,
    val deleted: Int = 0,
    val pulledToVault: Int = 0,
    val conflicts: Int = 0
) {
    fun summary(): String {
        val base = "Synced: +$inserted, ~$updated, -$deleted, ←$pulledToVault from Device calendar"
        return if (conflicts > 0) "$base, !$conflicts conflicts" else base
    }
}

object CalendarSyncPlanner {
    private val MARKER_REGEX = Regex("\\[TaskUtil:([^\\]]+)\\]")

    fun taskSyncKey(task: TaskItem): String {
        return task.stableId?.takeIf { it.isNotBlank() }
            ?: "${task.source.relativePath}::${task.title}"
    }

    fun extractTaskKey(description: String?): String? {
        if (description.isNullOrBlank()) return null
        return MARKER_REGEX.find(description)?.groupValues?.get(1)?.trim()
    }

    fun effectiveSchedule(task: TaskItem): CalendarSchedule? {
        return when {
            !task.scheduledDate.isNullOrBlank() -> CalendarSchedule(
                date = task.scheduledDate!!,
                time = task.scheduledTime,
                durationMinutes = task.durationMinutes,
                usesScheduledField = true
            )
            !task.dueDate.isNullOrBlank() -> CalendarSchedule(
                date = task.dueDate!!,
                time = task.dueTime,
                durationMinutes = task.durationMinutes,
                usesScheduledField = false
            )
            else -> null
        }
    }

    fun expectedEventTitle(task: TaskItem): String {
        return if (task.status == TaskStatus.DONE) "✓ ${task.title}" else task.title
    }

    fun effectiveDuration(time: String?, durationMinutes: Int?): Int? {
        return if (time != null) (durationMinutes ?: 60) else null
    }

    fun computeActions(
        tasks: List<TaskItem>,
        existingRecords: Map<String, CalendarSyncRecord>,
        remoteEventsById: Map<Long, CalendarRemoteEvent>,
        removeCompleted: Boolean
    ): List<CalendarSyncAction> {
        val actions = mutableListOf<CalendarSyncAction>()
        val remoteByTaskKey = remoteEventsById.values
            .filter { !it.taskKey.isNullOrBlank() }
            .associateBy { it.taskKey!! }
        val activeKeys = HashSet<String>()

        for (task in tasks) {
            val key = taskSyncKey(task)
            activeKeys.add(key)
            val record = existingRecords[key]
            val sched = effectiveSchedule(task)
            val shouldExist = sched != null &&
                task.status != TaskStatus.CANCELLED &&
                !(removeCompleted && task.status == TaskStatus.DONE)

            if (!shouldExist) {
                val targetId = record?.eventId ?: remoteByTaskKey[key]?.eventId
                if (targetId != null) {
                    actions.add(CalendarSyncAction.DeleteEvent(targetId, key))
                }
                continue
            }

            val schedule = sched!!
            val mappedRemote = record?.let { remoteEventsById[it.eventId] } ?: remoteByTaskKey[key]
            if (mappedRemote != null) {
                val recordEffDuration = effectiveDuration(record?.syncedTime, record?.syncedDurationMinutes)
                val schedEffDuration = effectiveDuration(schedule.time, schedule.durationMinutes)
                val remoteEffDuration = effectiveDuration(mappedRemote.time, mappedRemote.durationMinutes)

                val expectedTitle = expectedEventTitle(task)
                val remoteScheduleChanged = record != null && (
                    mappedRemote.date != record.syncedDate ||
                        mappedRemote.time != record.syncedTime ||
                        (mappedRemote.time != null && remoteEffDuration != recordEffDuration)
                    )
                val remoteTitleChanged = record != null && mappedRemote.title != record.syncedTitle
                val remoteChanged = remoteScheduleChanged || remoteTitleChanged

                val taskScheduleChanged = record != null && (
                    schedule.date != record.syncedDate ||
                        schedule.time != record.syncedTime ||
                        (schedule.time != null && schedEffDuration != recordEffDuration)
                    )
                val taskTitleOrStatusChanged = record != null && (
                    expectedTitle != record.syncedTitle ||
                        (task.status == TaskStatus.DONE) != record.syncedCompleted
                    )
                val taskChanged = taskScheduleChanged || taskTitleOrStatusChanged

                val alreadyMatches = mappedRemote.title == expectedTitle &&
                    mappedRemote.date == schedule.date &&
                    mappedRemote.time == schedule.time &&
                    (schedule.time == null || remoteEffDuration == schedEffDuration)

                if (record != null && remoteChanged && taskChanged) {
                    if (!alreadyMatches) {
                        actions.add(
                            CalendarSyncAction.Conflict(
                                task = task,
                                taskKey = key,
                                eventId = mappedRemote.eventId,
                                reason = "Both vault task and calendar event changed since last sync"
                            )
                        )
                    }
                } else if (record != null && remoteScheduleChanged && !taskChanged) {
                    actions.add(
                        CalendarSyncAction.PullFromCalendarToTask(
                            task = task,
                            taskKey = key,
                            eventId = mappedRemote.eventId,
                            newDate = mappedRemote.date,
                            newTime = mappedRemote.time,
                            newDurationMinutes = if (mappedRemote.time != null) mappedRemote.durationMinutes else null,
                            usesScheduledField = schedule.usesScheduledField
                        )
                    )
                } else {
                    val needsUpdate = mappedRemote.title != expectedTitle ||
                        mappedRemote.date != schedule.date ||
                        mappedRemote.time != schedule.time ||
                        (schedule.time != null && mappedRemote.durationMinutes != schedEffDuration) ||
                        record?.eventId != mappedRemote.eventId

                    if (needsUpdate) {
                        actions.add(
                            CalendarSyncAction.UpdateEvent(
                                eventId = mappedRemote.eventId,
                                task = task,
                                taskKey = key,
                                date = schedule.date,
                                time = schedule.time,
                                durationMinutes = schedule.durationMinutes
                            )
                        )
                    }
                }
            } else {
                actions.add(
                    CalendarSyncAction.InsertEvent(
                        task = task,
                        taskKey = key,
                        date = schedule.date,
                        time = schedule.time,
                        durationMinutes = schedule.durationMinutes
                    )
                )
            }
        }

        // Clean up orphaned records for deleted tasks
        for ((key, record) in existingRecords) {
            if (key !in activeKeys && remoteEventsById.containsKey(record.eventId)) {
                actions.add(CalendarSyncAction.DeleteEvent(record.eventId, key))
            }
        }

        return actions
    }
}

object CalendarSyncManager {
    private const val STATE_FILE = "gcal_sync_state.json"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun hasCalendarPermissions(context: Context): Boolean {
        val readOk = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        val writeOk = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        return readOk && writeOk
    }

    suspend fun listWritableCalendars(context: Context): List<DeviceCalendar> = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions(context)) return@withContext emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val selectionArgs = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        val result = mutableListOf<DeviceCalendar>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CalendarContract.Calendars._ID)
                val nameIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accNameIdx = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
                val accTypeIdx = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_TYPE)
                val colorIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_COLOR)
                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val accName = if (accNameIdx >= 0) cursor.getString(accNameIdx).orEmpty() else ""
                    val accType = if (accTypeIdx >= 0) cursor.getString(accTypeIdx).orEmpty() else ""
                    val color = if (colorIdx >= 0) cursor.getInt(colorIdx) else null
                    val isGoogle = accType.equals("com.google", ignoreCase = true)
                    result.add(
                        DeviceCalendar(
                            id = id,
                            displayName = displayName.ifBlank { accName.ifBlank { "Calendar #$id" } },
                            accountName = accName,
                            accountType = accType,
                            color = color,
                            isGoogle = isGoogle
                        )
                    )
                }
            }
        }
        result.sortedWith(compareByDescending<DeviceCalendar> { it.isGoogle }.thenBy { it.displayName.lowercase() })
    }

    suspend fun syncWithVault(
        context: Context,
        tasks: List<TaskItem>,
        calendarId: Long,
        removeCompleted: Boolean,
        service: VaultTaskService
    ): CalendarSyncReport = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions(context)) return@withContext CalendarSyncReport()

        val stateFile = File(context.filesDir, STATE_FILE)
        val records = loadRecords(stateFile).toMutableMap()
        val remoteEvents = queryTaskUtilEvents(context, calendarId)
        val actions = CalendarSyncPlanner.computeActions(
            tasks = tasks,
            existingRecords = records,
            remoteEventsById = remoteEvents,
            removeCompleted = removeCompleted
        )

        var inserted = 0
        var updated = 0
        var deleted = 0
        var pulled = 0
        var conflicts = 0
        val syncedAt = System.currentTimeMillis()

        for (action in actions) {
            when (action) {
                is CalendarSyncAction.InsertEvent -> {
                    val newId = insertCalendarEvent(context, calendarId, action.task, action.taskKey, action.date, action.time, action.durationMinutes)
                    if (newId != null) {
                        records[action.taskKey] = CalendarSyncRecord(
                            taskKey = action.taskKey,
                            eventId = newId,
                            calendarId = calendarId,
                            syncedDate = action.date,
                            syncedTime = action.time,
                            syncedDurationMinutes = CalendarSyncPlanner.effectiveDuration(action.time, action.durationMinutes),
                            syncedTitle = CalendarSyncPlanner.expectedEventTitle(action.task),
                            syncedCompleted = action.task.status == TaskStatus.DONE,
                            lastSyncedAtMillis = syncedAt
                        )
                        inserted++
                    }
                }
                is CalendarSyncAction.UpdateEvent -> {
                    updateCalendarEvent(context, action.eventId, action.task, action.taskKey, action.date, action.time, action.durationMinutes)
                    records[action.taskKey] = CalendarSyncRecord(
                        taskKey = action.taskKey,
                        eventId = action.eventId,
                        calendarId = calendarId,
                        syncedDate = action.date,
                        syncedTime = action.time,
                        syncedDurationMinutes = CalendarSyncPlanner.effectiveDuration(action.time, action.durationMinutes),
                        syncedTitle = CalendarSyncPlanner.expectedEventTitle(action.task),
                        syncedCompleted = action.task.status == TaskStatus.DONE,
                        lastSyncedAtMillis = syncedAt
                    )
                    updated++
                }
                is CalendarSyncAction.DeleteEvent -> {
                    val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, action.eventId)
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    records.remove(action.taskKey)
                    deleted++
                }
                is CalendarSyncAction.PullFromCalendarToTask -> {
                    val mutation = if (action.usesScheduledField) {
                        TaskMutation(
                            scheduledDate = action.newDate,
                            scheduledTime = action.newTime,
                            clearScheduledTime = action.newTime == null,
                            durationMinutes = action.newDurationMinutes
                        )
                    } else {
                        TaskMutation(
                            dueDate = action.newDate,
                            dueTime = action.newTime,
                            clearDueTime = action.newTime == null,
                            durationMinutes = action.newDurationMinutes
                        )
                    }
                    runCatching {
                        service.updateTask(action.task.id, mutation)
                        records[action.taskKey] = CalendarSyncRecord(
                            taskKey = action.taskKey,
                            eventId = action.eventId,
                            calendarId = calendarId,
                            syncedDate = action.newDate,
                            syncedTime = action.newTime,
                            syncedDurationMinutes = action.newDurationMinutes,
                            syncedTitle = CalendarSyncPlanner.expectedEventTitle(action.task),
                            syncedCompleted = action.task.status == TaskStatus.DONE,
                            lastSyncedAtMillis = syncedAt
                        )
                        pulled++
                    }
                }
                is CalendarSyncAction.Conflict -> {
                    // Abort conflicting simultaneous edits instead of overwriting either side.
                    conflicts++
                }
            }
        }

        saveRecords(stateFile, records)
        CalendarSyncReport(inserted = inserted, updated = updated, deleted = deleted, pulledToVault = pulled, conflicts = conflicts)
    }

    fun openTaskInCalendar(context: Context, task: TaskItem): Boolean {
        val stateFile = File(context.filesDir, STATE_FILE)
        val records = loadRecords(stateFile)
        val key = CalendarSyncPlanner.taskSyncKey(task)
        val existingEventId = records[key]?.eventId

        if (existingEventId != null) {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                data = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingEventId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                setPackage("com.google.android.calendar")
            }
            if (runCatching { context.startActivity(viewIntent) }.isSuccess) return true
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                data = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingEventId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching { context.startActivity(fallback) }.isSuccess
        }

        val sched = CalendarSyncPlanner.effectiveSchedule(task)
        val (startMillis, endMillis, allDay) = if (sched != null) {
            computeEventBounds(sched.date, sched.time, sched.durationMinutes)
        } else {
            val today = LocalDate.now().toString()
            computeEventBounds(today, null, null)
        }

        val insertIntent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(CalendarContract.Events.TITLE, task.title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
            putExtra(CalendarContract.Events.DESCRIPTION, buildEventDescription(task, key))
        }
        return runCatching { context.startActivity(insertIntent) }.isSuccess
    }

    private fun queryTaskUtilEvents(context: Context, calendarId: Long): Map<Long, CalendarRemoteEvent> {
        val map = mutableMapOf<Long, CalendarRemoteEvent>()
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.DELETED
        )
        val selection = "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DELETED} = 0"
        val args = arrayOf(calendarId.toString())
        val zone = ZoneId.systemDefault()

        runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                args,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CalendarContract.Events._ID)
                val titleIdx = cursor.getColumnIndex(CalendarContract.Events.TITLE)
                val descIdx = cursor.getColumnIndex(CalendarContract.Events.DESCRIPTION)
                val startIdx = cursor.getColumnIndex(CalendarContract.Events.DTSTART)
                val endIdx = cursor.getColumnIndex(CalendarContract.Events.DTEND)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Events.ALL_DAY)

                while (cursor.moveToNext()) {
                    val eventId = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val desc = if (descIdx >= 0) cursor.getString(descIdx) else null
                    val taskKey = CalendarSyncPlanner.extractTaskKey(desc) ?: continue
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else ""
                    val dtStart = if (startIdx >= 0) cursor.getLong(startIdx) else 0L
                    val dtEnd = if (endIdx >= 0) cursor.getLong(endIdx) else dtStart
                    val allDay = if (allDayIdx >= 0) cursor.getInt(allDayIdx) == 1 else false

                    val (dateStr, timeStr, durMins) = if (allDay) {
                        val date = Instant.ofEpochMilli(dtStart).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        Triple(date, null, null)
                    } else {
                        val ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(dtStart), zone)
                        val dur = ((dtEnd - dtStart) / 60_000L).toInt().takeIf { it > 0 }
                        Triple(ldt.toLocalDate().toString(), "%02d:%02d".format(ldt.hour, ldt.minute), dur)
                    }

                    map[eventId] = CalendarRemoteEvent(
                        eventId = eventId,
                        taskKey = taskKey,
                        title = title,
                        date = dateStr,
                        time = timeStr,
                        durationMinutes = durMins,
                        allDay = allDay
                    )
                }
            }
        }
        return map
    }

    private fun insertCalendarEvent(
        context: Context,
        calendarId: Long,
        task: TaskItem,
        taskKey: String,
        date: String,
        time: String?,
        durationMinutes: Int?
    ): Long? {
        val values = buildEventContentValues(calendarId, task, taskKey, date, time, durationMinutes)
        val insertedUri = runCatching {
            context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
        }.getOrNull() ?: return null
        return runCatching { ContentUris.parseId(insertedUri) }.getOrNull()
    }

    private fun updateCalendarEvent(
        context: Context,
        eventId: Long,
        task: TaskItem,
        taskKey: String,
        date: String,
        time: String?,
        durationMinutes: Int?
    ) {
        val values = buildEventContentValues(null, task, taskKey, date, time, durationMinutes)
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        runCatching { context.contentResolver.update(uri, values, null, null) }
    }

    private fun buildEventContentValues(
        calendarId: Long?,
        task: TaskItem,
        taskKey: String,
        date: String,
        time: String?,
        durationMinutes: Int?
    ): ContentValues {
        val (startMillis, endMillis, allDay) = computeEventBounds(date, time, durationMinutes)
        return ContentValues().apply {
            if (calendarId != null) put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, CalendarSyncPlanner.expectedEventTitle(task))
            put(CalendarContract.Events.DESCRIPTION, buildEventDescription(task, taskKey))
            put(CalendarContract.Events.DTSTART, startMillis)
            put(CalendarContract.Events.DTEND, endMillis)
            put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
            put(CalendarContract.Events.EVENT_TIMEZONE, if (allDay) "UTC" else ZoneId.systemDefault().id)
        }
    }

    private fun computeEventBounds(date: String, time: String?, durationMinutes: Int?): Triple<Long, Long, Boolean> {
        val parsedDate = runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now() }
        return if (time.isNullOrBlank()) {
            val start = parsedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val end = parsedDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            Triple(start, end, true)
        } else {
            val ldt = runCatching { LocalDateTime.parse("${parsedDate}T$time") }
                .getOrElse { parsedDate.atTime(9, 0) }
            val start = ldt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val end = start + ((durationMinutes ?: 60) * 60_000L)
            Triple(start, end, false)
        }
    }

    private fun buildEventDescription(task: TaskItem, taskKey: String): String {
        return buildString {
            if (!task.description.isNullOrBlank()) {
                append(task.description!!.trim())
                append("\n\n")
            }
            if (task.effectiveProjects.isNotEmpty()) {
                append("Project: ${task.effectiveProjects.joinToString(", ") { "[[$it]]" }}\n")
            }
            append("[TaskUtil:$taskKey]\n")
            append(task.deeplink)
        }
    }

    private fun loadRecords(file: File): Map<String, CalendarSyncRecord> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val list = json.decodeFromString<List<CalendarSyncRecord>>(file.readText())
            list.associateBy { it.taskKey }
        }.getOrElse { emptyMap() }
    }

    private fun saveRecords(file: File, records: Map<String, CalendarSyncRecord>) {
        runCatching {
            file.writeText(json.encodeToString(records.values.toList()))
        }
    }
}
