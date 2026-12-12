package dev.taskforge.core.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@Serializable
enum class RecurrenceFrequency(val rruleName: String, val humanUnit: String) {
    DAILY("DAILY", "day"),
    WEEKLY("WEEKLY", "week"),
    MONTHLY("MONTHLY", "month"),
    YEARLY("YEARLY", "year")
}

@Serializable
data class RecurrenceRule(
    val frequency: RecurrenceFrequency,
    val interval: Int = 1,
    val basedOnCompletion: Boolean = false,
    val weekdays: List<Int> = emptyList(),
    val basis: String = "due"
) {
    fun toRRule(): String {
        val parts = mutableListOf("FREQ=${frequency.rruleName}")
        if (interval > 1) parts.add("INTERVAL=$interval")
        if (weekdays.isNotEmpty()) {
            val byDay = weekdays.mapNotNull { dayOfWeekCode(it) }.joinToString(",")
            if (byDay.isNotEmpty()) parts.add("BYDAY=$byDay")
        }
        return parts.joinToString(";")
    }

    fun toEmojiPhrase(): String {
        val base = if (interval <= 1) {
            "every ${frequency.humanUnit}"
        } else {
            "every $interval ${frequency.humanUnit}s"
        }
        val daySuffix = if (weekdays.isNotEmpty()) {
            val names = weekdays.mapNotNull { shortDayName(it) }.joinToString(",")
            if (names.isNotEmpty()) " on $names" else ""
        } else ""
        val doneSuffix = if (basedOnCompletion) " when done" else ""
        return "$base$daySuffix$doneSuffix"
    }

    fun nextOccurrence(from: LocalDate): LocalDate {
        val step = interval.coerceAtLeast(1).toLong()
        if (frequency == RecurrenceFrequency.WEEKLY && weekdays.isNotEmpty()) {
            val sortedDays = weekdays.sorted()
            val nextSameWeek = sortedDays.firstOrNull { it > from.dayOfWeek.value }
            if (nextSameWeek != null) {
                return from.with(TemporalAdjusters.next(DayOfWeek.of(nextSameWeek)))
            }
            val firstDay = DayOfWeek.of(sortedDays.first())
            return from.plusWeeks(step - 1).with(TemporalAdjusters.next(firstDay))
        }
        return when (frequency) {
            RecurrenceFrequency.DAILY -> from.plusDays(step)
            RecurrenceFrequency.WEEKLY -> from.plusWeeks(step)
            RecurrenceFrequency.MONTHLY -> from.plusMonths(step)
            RecurrenceFrequency.YEARLY -> from.plusYears(step)
        }
    }

    companion object {
        private val EVERY_REGEX = Regex(
            "^every\\s+(?:(\\d+)\\s+)?(day|days|daily|week|weeks|weekly|month|months|monthly|year|years|yearly)(?:\\s+on\\s+([a-z,\\s]+?))?(?:\\s+(when\\s+done))?$",
            RegexOption.IGNORE_CASE
        )

        fun parse(raw: String?): RecurrenceRule? {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val withoutPrefix = trimmed.removePrefix("RRULE:").removePrefix("rrule:").trim()

            if (withoutPrefix.contains("FREQ=", ignoreCase = true)) {
                var freq: RecurrenceFrequency? = null
                var interval = 1
                var weekdays = emptyList<Int>()
                for (part in withoutPrefix.split(';')) {
                    val kv = part.split('=', limit = 2)
                    if (kv.size != 2) continue
                    val key = kv[0].trim().uppercase()
                    val value = kv[1].trim().uppercase()
                    when (key) {
                        "FREQ" -> freq = RecurrenceFrequency.entries.firstOrNull { it.rruleName == value }
                        "INTERVAL" -> interval = value.toIntOrNull()?.coerceAtLeast(1) ?: 1
                        "BYDAY" -> weekdays = value.split(',').mapNotNull { parseDayToken(it.trim()) }
                    }
                }
                return freq?.let { RecurrenceRule(it, interval, weekdays = weekdays) }
            }

            val normalized = withoutPrefix.lowercase()
            val whenDone = normalized.endsWith("when done")
            val stripped = normalized.removeSuffix("when done").trim()

            return when (stripped) {
                "daily" -> RecurrenceRule(RecurrenceFrequency.DAILY, 1, basedOnCompletion = whenDone)
                "weekly" -> RecurrenceRule(RecurrenceFrequency.WEEKLY, 1, basedOnCompletion = whenDone)
                "monthly" -> RecurrenceRule(RecurrenceFrequency.MONTHLY, 1, basedOnCompletion = whenDone)
                "yearly", "annually" -> RecurrenceRule(RecurrenceFrequency.YEARLY, 1, basedOnCompletion = whenDone)
                "every weekday" -> RecurrenceRule(
                    RecurrenceFrequency.WEEKLY,
                    1,
                    basedOnCompletion = whenDone,
                    weekdays = listOf(1, 2, 3, 4, 5)
                )
                else -> {
                    val match = EVERY_REGEX.matchEntire(normalized) ?: return null
                    val interval = match.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val unit = match.groupValues[2]
                    val freq = when {
                        unit.startsWith("day") || unit == "daily" -> RecurrenceFrequency.DAILY
                        unit.startsWith("week") || unit == "weekly" -> RecurrenceFrequency.WEEKLY
                        unit.startsWith("month") || unit == "monthly" -> RecurrenceFrequency.MONTHLY
                        unit.startsWith("year") || unit == "yearly" -> RecurrenceFrequency.YEARLY
                        else -> return null
                    }
                    val daysRaw = match.groupValues[3].trim()
                    val weekdays = if (daysRaw.isNotEmpty()) {
                        daysRaw.split(',').mapNotNull { parseDayToken(it.trim()) }
                    } else emptyList()
                    val hasWhenDone = match.groupValues[4].isNotBlank() || whenDone
                    RecurrenceRule(freq, interval, basedOnCompletion = hasWhenDone, weekdays = weekdays)
                }
            }
        }

        private fun parseDayToken(tok: String): Int? = when (tok.lowercase().take(2)) {
            "mo" -> DayOfWeek.MONDAY.value
            "tu" -> DayOfWeek.TUESDAY.value
            "we" -> DayOfWeek.WEDNESDAY.value
            "th" -> DayOfWeek.THURSDAY.value
            "fr" -> DayOfWeek.FRIDAY.value
            "sa" -> DayOfWeek.SATURDAY.value
            "su" -> DayOfWeek.SUNDAY.value
            else -> null
        }

        private fun dayOfWeekCode(day: Int): String? = when (day) {
            1 -> "MO"
            2 -> "TU"
            3 -> "WE"
            4 -> "TH"
            5 -> "FR"
            6 -> "SA"
            7 -> "SU"
            else -> null
        }

        private fun shortDayName(day: Int): String? = when (day) {
            1 -> "mon"
            2 -> "tue"
            3 -> "wed"
            4 -> "thu"
            5 -> "fri"
            6 -> "sat"
            7 -> "sun"
            else -> null
        }
    }
}
