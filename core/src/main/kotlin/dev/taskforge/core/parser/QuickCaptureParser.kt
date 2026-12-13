package dev.taskforge.core.parser

import dev.taskforge.core.model.NewTaskRequest
import dev.taskforge.core.model.RecurrenceRule
import dev.taskforge.core.model.TaskPriority
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Parses natural quick-capture expressions such as:
 * "Submit logic homework !high @tomorrow 2-4pm ~2026-12-15 ^2026-12-18T08:00 @desk #uni [[Uniwersytet]] every week"
 */
object QuickCaptureParser {
    private val PLUS_WIKILINK_REGEX = Regex("\\+\\[\\[([^\\]|]+)(?:\\|[^\\]]*)?\\]\\]")
    private val WIKILINK_REGEX = Regex("\\[\\[([^\\]|]+)(?:\\|[^\\]]*)?\\]\\]")
    private val PLUS_PROJECT_REGEX = Regex("(?:^|\\s)\\+([a-zA-Z0-9_-]+)")
    private val TAG_REGEX = Regex("(?:^|\\s)#([a-zA-Z0-9_/-]+)")
    private val PRIORITY_REGEX = Regex("(?:^|\\s)!(highest|urgent|high|medium|med|low|lowest)\\b", RegexOption.IGNORE_CASE)
    private val DUE_REGEX = Regex("(?:^|\\s)@(today|tomorrow|next-?mon|next-?week|\\+\\d+d|\\d{4}-\\d{2}-\\d{2})(?:T(\\d{2}:\\d{2}))?\\b", RegexOption.IGNORE_CASE)
    private val CONTEXT_REGEX = Regex("(?:^|\\s)@([a-zA-Z0-9_/-]+)")
    private val SCHEDULED_REGEX = Regex("(?:^|\\s)~(today|tomorrow|next-?mon|next-?week|\\+\\d+d|\\d{4}-\\d{2}-\\d{2})(?:T(\\d{2}:\\d{2}))?\\b", RegexOption.IGNORE_CASE)
    private val START_PREFIX_REGEX = Regex("(?:^|\\s)start:(today|tomorrow|next-?mon|next-?week|\\+\\d+d|\\d{4}-\\d{2}-\\d{2})(?:T(\\d{2}:\\d{2}))?\\b", RegexOption.IGNORE_CASE)
    private val START_REGEX = Regex("(?:^|\\s)🛫\\s*(today|tomorrow|next-?mon|next-?week|\\+\\d+d|\\d{4}-\\d{2}-\\d{2})(?:T(\\d{2}:\\d{2}))?\\b", RegexOption.IGNORE_CASE)
    private val REMINDER_DATE_TIME_REGEX = Regex("(?:^|\\s)\\^(today|tomorrow|next-?mon|next-?week|\\+\\d+d|\\d{4}-\\d{2}-\\d{2})(?:T(\\d{2}:\\d{2}))?\\b", RegexOption.IGNORE_CASE)
    private val REMINDER_TIME_ONLY_REGEX = Regex("(?:^|\\s)\\^(\\d{1,2}:\\d{2})\\b")
    private val EVERY_REGEX = Regex("(?:^|\\s)(every\\s+(?:\\d+\\s+)?(?:day|days|daily|week|weeks|weekly|month|months|monthly|year|years|yearly|weekday)(?:\\s+on\\s+[a-z,\\s]+?)?(?:\\s+when\\s+done)?)\\b", RegexOption.IGNORE_CASE)
    private val TIME_RANGE_REGEX = Regex("(?:^|\\s)(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)\\s*-\\s*(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)\\b", RegexOption.IGNORE_CASE)
    private val STANDALONE_TIME_REGEX = Regex("(?:^|\\s)(?:at\\s+)?(noon|midnight|\\d{1,2}:\\d{2}\\s*(?:am|pm)?|\\d{1,2}\\s*(?:am|pm))\\b", RegexOption.IGNORE_CASE)
    private val DURATION_REGEX = Regex("(?:^|\\s)(?:for\\s+)?(?:(\\d+)\\s*h(?:ours?|rs?)?\\s*(\\d+)\\s*m(?:in(?:utes?|s)?)?|(\\d+)\\s*h(?:ours?|rs?)?|(\\d+)\\s*m(?:in(?:utes?|s)?)?)\\b", RegexOption.IGNORE_CASE)

    fun parse(input: String, today: LocalDate = LocalDate.now()): NewTaskRequest {
        var text = input.trim()
        val projects = mutableListOf<String>()
        val tags = mutableListOf<String>()
        val contexts = mutableListOf<String>()
        var priority = TaskPriority.NONE
        var dueDate: String? = null
        var dueTime: String? = null
        var scheduledDate: String? = null
        var scheduledTime: String? = null
        var startDate: String? = null
        var startTime: String? = null
        var durationMinutes: Int? = null
        var reminderAt: String? = null
        var recurrence: RecurrenceRule? = null

        PLUS_WIKILINK_REGEX.findAll(text).toList().forEach {
            projects.add(it.groupValues[1].trim())
        }
        text = PLUS_WIKILINK_REGEX.replace(text, " ")

        WIKILINK_REGEX.findAll(text).toList().forEach {
            projects.add(it.groupValues[1].trim())
        }
        text = WIKILINK_REGEX.replace(text, " ")

        PLUS_PROJECT_REGEX.findAll(text).toList().forEach {
            projects.add(it.groupValues[1].trim())
        }
        text = PLUS_PROJECT_REGEX.replace(text, " ")

        TAG_REGEX.findAll(text).toList().forEach {
            tags.add(it.groupValues[1])
        }
        text = TAG_REGEX.replace(text, " ")

        PRIORITY_REGEX.find(text)?.let {
            priority = TaskPriority.fromString(it.groupValues[1])
            text = text.replaceFirst(it.value, " ")
        }

        DUE_REGEX.find(text)?.let {
            dueDate = resolveDateToken(it.groupValues[1], today)?.toString()
            dueTime = it.groupValues[2].takeIf { t -> t.isNotBlank() }
            text = text.replaceFirst(it.value, " ")
        }

        CONTEXT_REGEX.findAll(text).toList().forEach {
            contexts.add(it.groupValues[1])
        }
        text = CONTEXT_REGEX.replace(text, " ")

        SCHEDULED_REGEX.find(text)?.let {
            scheduledDate = resolveDateToken(it.groupValues[1], today)?.toString()
            scheduledTime = it.groupValues[2].takeIf { t -> t.isNotBlank() }
            text = text.replaceFirst(it.value, " ")
        }

        START_PREFIX_REGEX.find(text)?.let {
            startDate = resolveDateToken(it.groupValues[1], today)?.toString()
            startTime = it.groupValues[2].takeIf { t -> t.isNotBlank() }
            text = text.replaceFirst(it.value, " ")
        }

        START_REGEX.find(text)?.let {
            startDate = resolveDateToken(it.groupValues[1], today)?.toString()
            startTime = it.groupValues[2].takeIf { t -> t.isNotBlank() }
            text = text.replaceFirst(it.value, " ")
        }

        REMINDER_DATE_TIME_REGEX.find(text)?.let {
            val resolvedDate = resolveDateToken(it.groupValues[1], today)?.toString()
            if (resolvedDate != null) {
                val remTime = it.groupValues[2].takeIf { t -> t.isNotBlank() } ?: "09:00"
                reminderAt = "${resolvedDate}T$remTime"
                text = text.replaceFirst(it.value, " ")
            }
        }
        if (reminderAt == null) {
            REMINDER_TIME_ONLY_REGEX.find(text)?.let { m ->
                val parts = m.groupValues[1].split(':')
                val hour = parts.getOrNull(0)?.toIntOrNull()
                val minute = parts.getOrNull(1)?.toIntOrNull()
                if (hour != null && minute != null && hour in 0..23 && minute in 0..59) {
                    val baseDate = dueDate ?: scheduledDate ?: today.toString()
                    reminderAt = "${baseDate}T%02d:%02d".format(hour, minute)
                    text = text.replaceFirst(m.value, " ")
                }
            }
        }

        EVERY_REGEX.find(text)?.let {
            recurrence = RecurrenceRule.parse(it.groupValues[1])
            text = text.replaceFirst(it.value, " ")
        }

        // Parse time range (e.g. 2-4pm, 14:00-15:30) only when am/pm or ':' is present
        var parsedTime: String? = null
        val rangeMatch = TIME_RANGE_REGEX.findAll(text).firstOrNull { m ->
            val raw = m.value.lowercase()
            raw.contains("am") || raw.contains("pm") || raw.contains(":")
        }
        if (rangeMatch != null) {
            val startRaw = rangeMatch.groupValues[1].trim()
            val endRaw = rangeMatch.groupValues[2].trim()
            val parsedRange = parseTimeRange(startRaw, endRaw)
            if (parsedRange != null) {
                parsedTime = parsedRange.first
                durationMinutes = parsedRange.second
                text = text.replaceFirst(rangeMatch.value, " ")
            }
        }

        if (parsedTime == null) {
            STANDALONE_TIME_REGEX.find(text)?.let { m ->
                val t = parseSingleTime(m.groupValues[1].trim())
                if (t != null) {
                    parsedTime = "%02d:%02d".format(t.first, t.second)
                    text = text.replaceFirst(m.value, " ")
                }
            }
        }

        if (durationMinutes == null) {
            DURATION_REGEX.find(text)?.let { m ->
                val mins = when {
                    m.groupValues[1].isNotEmpty() && m.groupValues[2].isNotEmpty() ->
                        m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
                    m.groupValues[3].isNotEmpty() -> m.groupValues[3].toInt() * 60
                    m.groupValues[4].isNotEmpty() -> m.groupValues[4].toInt()
                    else -> null
                }
                if (mins != null && mins > 0) {
                    durationMinutes = mins
                    text = text.replaceFirst(m.value, " ")
                }
            }
        }

        if (parsedTime != null) {
            if (scheduledDate != null && dueDate == null) {
                if (scheduledTime == null) scheduledTime = parsedTime
            } else {
                if (dueDate == null && scheduledDate == null) {
                    dueDate = today.toString()
                }
                if (dueTime == null) dueTime = parsedTime
            }
        }

        val cleanedTitle = text.replace(Regex("\\s+"), " ").trim()
        val distinctProjects = projects.distinct()
        return NewTaskRequest(
            title = cleanedTitle.ifEmpty { input.trim() },
            priority = priority,
            dueDate = dueDate,
            dueTime = dueTime,
            scheduledDate = scheduledDate,
            scheduledTime = scheduledTime,
            startDate = startDate,
            startTime = startTime,
            project = distinctProjects.firstOrNull(),
            projects = distinctProjects,
            contexts = contexts.distinct(),
            durationMinutes = durationMinutes,
            tags = tags.distinct(),
            recurrence = recurrence,
            reminderAt = reminderAt
        )
    }

    private fun parseTimeRange(startRaw: String, endRaw: String): Pair<String, Int>? {
        val endSuffix = Regex("(am|pm)$", RegexOption.IGNORE_CASE).find(endRaw)?.groupValues?.get(1)?.lowercase()
        val startHasSuffix = Regex("(am|pm)$", RegexOption.IGNORE_CASE).containsMatchIn(startRaw)
        val effectiveStartRaw = if (!startHasSuffix && endSuffix != null) {
            val sHour = startRaw.substringBefore(':').trim().toIntOrNull()
            val eHour = endRaw.replace(Regex("(am|pm)$", RegexOption.IGNORE_CASE), "").substringBefore(':').trim().toIntOrNull()
            if (sHour != null && eHour != null && sHour <= eHour && sHour <= 12) "$startRaw$endSuffix" else startRaw
        } else startRaw

        val start = parseSingleTime(effectiveStartRaw) ?: return null
        val end = parseSingleTime(endRaw) ?: return null
        val startMin = start.first * 60 + start.second
        var endMin = end.first * 60 + end.second
        if (endMin <= startMin) endMin += 12 * 60
        if (endMin <= startMin) return null
        val dur = endMin - startMin
        return "%02d:%02d".format(start.first, start.second) to dur
    }

    private fun parseSingleTime(raw: String): Pair<Int, Int>? {
        val norm = raw.trim().lowercase()
        if (norm == "noon") return 12 to 0
        if (norm == "midnight") return 0 to 0
        val match = Regex("^(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?$").matchEntire(norm) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val ampm = match.groupValues[3]
        if (minute !in 0..59) return null
        if (ampm == "pm" && hour in 1..11) hour += 12
        if (ampm == "am" && hour == 12) hour = 0
        if (hour !in 0..23) return null
        return hour to minute
    }

    private fun resolveDateToken(token: String, today: LocalDate): LocalDate? {
        return when (val norm = token.lowercase()) {
            "today" -> today
            "tomorrow" -> today.plusDays(1)
            "nextmon", "next-mon" -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
            "nextweek", "next-week" -> today.plusWeeks(1)
            else -> if (norm.startsWith("+") && norm.endsWith("d")) {
                val days = norm.substring(1, norm.length - 1).toLongOrNull() ?: return null
                today.plusDays(days)
            } else {
                runCatching { LocalDate.parse(token) }.getOrNull()
            }
        }
    }
}
