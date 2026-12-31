package dev.taskutil.android.ui

import dev.taskutil.core.model.ProjectItem
import dev.taskutil.core.model.TaskPriority
import dev.taskutil.core.service.MetadataBucket

enum class SuggestionKind(val sectionLabel: String) {
    TAG("TAGS"),
    CONTEXT("CONTEXTS & DATES"),
    PROJECT("PROJECTS"),
    PRIORITY("PRIORITY"),
    DUE_DATE("DUE DATES"),
    SCHEDULED_DATE("SCHEDULED DATES"),
    REMINDER("REMINDERS")
}

data class ActiveTokenSpan(
    val kind: SuggestionKind,
    val trigger: String,   // "#", "@", "+", "[[", "!", "~"
    val query: String,     // text after trigger up to cursor
    val startIndex: Int,   // index of trigger in full text
    val endIndex: Int      // cursor position
)

data class QuickCaptureSuggestion(
    val kind: SuggestionKind,
    val label: String,
    val insertText: String,
    val count: Int? = null,
    val colorHex: String? = null,
    val icon: String? = null,
    val subtitle: String? = null
)

object QuickCaptureSuggestions {

    private val DATE_PRESETS = listOf(
        "today" to "Today",
        "tomorrow" to "Tomorrow",
        "next-mon" to "Next Monday",
        "next-week" to "Next Week",
        "+3d" to "In 3 days"
    )

    /**
     * Detects an active token immediately preceding [cursor].
     * Supports dots, slashes, hyphens, and underscores inside `#`, `@`, `+`, `!`, `~` tokens,
     * as well as spaces inside unclosed `[[...` wikilinks.
     */
    fun detectActiveToken(text: String, cursor: Int): ActiveTokenSpan? {
        val safeCursor = cursor.coerceIn(0, text.length)
        if (safeCursor == 0) return null

        // Check for unclosed `[[` wikilink before cursor (may contain spaces)
        val openWiki = text.lastIndexOf("[[", startIndex = (safeCursor - 1).coerceAtLeast(0))
        if (openWiki != -1) {
            val between = text.substring(openWiki + 2, safeCursor)
            if (!between.contains("]]") && !between.contains('\n')) {
                val validStart = openWiki == 0 || text[openWiki - 1].isWhitespace() || text[openWiki - 1] == '+'
                if (validStart) {
                    val triggerStart = if (openWiki > 0 && text[openWiki - 1] == '+') openWiki - 1 else openWiki
                    val trigger = text.substring(triggerStart, openWiki + 2)
                    return ActiveTokenSpan(
                        kind = SuggestionKind.PROJECT,
                        trigger = trigger,
                        query = between,
                        startIndex = triggerStart,
                        endIndex = safeCursor
                    )
                }
            }
        }

        // Scan backward to whitespace
        var tokenStart = safeCursor
        while (tokenStart > 0 && !text[tokenStart - 1].isWhitespace()) {
            tokenStart--
        }
        if (tokenStart >= safeCursor) return null

        val token = text.substring(tokenStart, safeCursor)
        val first = token.first()
        val query = token.substring(1)

        val kind = when (first) {
            '#' -> SuggestionKind.TAG
            '@' -> SuggestionKind.CONTEXT
            '+' -> SuggestionKind.PROJECT
            '!' -> SuggestionKind.PRIORITY
            '~' -> SuggestionKind.SCHEDULED_DATE
            '^' -> SuggestionKind.REMINDER
            else -> return null
        }

        return ActiveTokenSpan(
            kind = kind,
            trigger = first.toString(),
            query = query,
            startIndex = tokenStart,
            endIndex = safeCursor
        )
    }

    fun computeSuggestions(
        span: ActiveTokenSpan,
        projects: List<ProjectItem>,
        projectSummaries: List<MetadataBucket>,
        tagSummaries: List<MetadataBucket>,
        contextSummaries: List<MetadataBucket>,
        maxItems: Int = 8
    ): List<QuickCaptureSuggestion> {
        val q = span.query.trim()
        return when (span.kind) {
            SuggestionKind.TAG -> {
                tagSummaries
                    .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
                    .sortedWith(
                        compareByDescending<MetadataBucket> { it.openCount + it.completedCount }
                            .thenBy { it.name.lowercase() }
                    )
                    .take(maxItems)
                    .map { bucket ->
                        QuickCaptureSuggestion(
                            kind = SuggestionKind.TAG,
                            label = "#${bucket.name}",
                            insertText = "#${bucket.name}",
                            count = bucket.openCount + bucket.completedCount
                        )
                    }
            }

            SuggestionKind.PROJECT -> {
                data class ProjSug(val name: String, val colorHex: String?, val icon: String?, val count: Int)
                val summaryMap = projectSummaries.associateBy { it.name.lowercase() }
                val merged = linkedMapOf<String, ProjSug>()
                projects.forEach { proj ->
                    val bucket = summaryMap[proj.name.lowercase()]
                    val count = bucket?.let { it.openCount + it.completedCount } ?: 0
                    merged[proj.name.lowercase()] = ProjSug(
                        name = proj.name,
                        colorHex = proj.colorHex ?: bucket?.colorHex,
                        icon = bucket?.icon ?: proj.icon,
                        count = count
                    )
                }
                projectSummaries.forEach { bucket ->
                    val key = bucket.name.lowercase()
                    if (!merged.containsKey(key)) {
                        merged[key] = ProjSug(
                            name = bucket.name,
                            colorHex = bucket.colorHex,
                            icon = bucket.icon,
                            count = bucket.openCount + bucket.completedCount
                        )
                    }
                }
                merged.values
                    .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
                    .sortedWith(
                        compareByDescending<ProjSug> { it.count }
                            .thenBy { it.name.lowercase() }
                    )
                    .take(maxItems)
                    .map { entry ->
                        val insert = when {
                            span.trigger.endsWith("[[") || entry.name.contains(' ') -> "[[${entry.name}]]"
                            else -> "+${entry.name}"
                        }
                        QuickCaptureSuggestion(
                            kind = SuggestionKind.PROJECT,
                            label = entry.name,
                            insertText = insert,
                            count = entry.count.takeIf { it > 0 },
                            colorHex = entry.colorHex,
                            icon = entry.icon
                        )
                    }
            }

            SuggestionKind.CONTEXT -> {
                val dateMatches = DATE_PRESETS
                    .filter { (token, desc) ->
                        q.isEmpty() || token.contains(q, ignoreCase = true) || desc.contains(q, ignoreCase = true)
                    }
                    .map { (token, desc) ->
                        QuickCaptureSuggestion(
                            kind = SuggestionKind.DUE_DATE,
                            label = "@$token",
                            insertText = "@$token",
                            subtitle = desc
                        )
                    }
                val contextMatches = contextSummaries
                    .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
                    .sortedWith(
                        compareByDescending<MetadataBucket> { it.openCount + it.completedCount }
                            .thenBy { it.name.lowercase() }
                    )
                    .map { bucket ->
                        QuickCaptureSuggestion(
                            kind = SuggestionKind.CONTEXT,
                            label = "@${bucket.name}",
                            insertText = "@${bucket.name}",
                            count = bucket.openCount + bucket.completedCount
                        )
                    }
                (dateMatches + contextMatches).take(maxItems)
            }

            SuggestionKind.PRIORITY -> {
                listOf(
                    TaskPriority.HIGHEST,
                    TaskPriority.HIGH,
                    TaskPriority.MEDIUM,
                    TaskPriority.LOW,
                    TaskPriority.LOWEST
                ).filter { prio ->
                    q.isEmpty() ||
                        prio.yamlValue.contains(q, ignoreCase = true) ||
                        prio.displayName.contains(q, ignoreCase = true)
                }.take(maxItems).map { prio ->
                    QuickCaptureSuggestion(
                        kind = SuggestionKind.PRIORITY,
                        label = "${prio.nerdGlyph()} ${prio.displayName}",
                        insertText = "!${prio.yamlValue}",
                        subtitle = "!${prio.yamlValue}"
                    )
                }
            }

            SuggestionKind.DUE_DATE, SuggestionKind.SCHEDULED_DATE -> {
                DATE_PRESETS
                    .filter { (token, desc) ->
                        q.isEmpty() || token.contains(q, ignoreCase = true) || desc.contains(q, ignoreCase = true)
                    }
                    .take(maxItems)
                    .map { (token, desc) ->
                        QuickCaptureSuggestion(
                            kind = SuggestionKind.SCHEDULED_DATE,
                            label = "~$token",
                            insertText = "~$token",
                            subtitle = desc
                        )
                    }
            }

            SuggestionKind.REMINDER -> {
                val reminderPresets = listOf(
                    "todayT18:00" to "Today 18:00",
                    "tomorrowT09:00" to "Tomorrow 09:00",
                    "tomorrowT18:00" to "Tomorrow 18:00",
                    "next-monT09:00" to "Next Monday 09:00",
                    "+3dT09:00" to "In 3 days 09:00"
                )
                reminderPresets
                    .filter { (token, desc) ->
                        q.isEmpty() || token.contains(q, ignoreCase = true) || desc.contains(q, ignoreCase = true)
                    }
                    .take(maxItems)
                    .map { (token, desc) ->
                        QuickCaptureSuggestion(
                            kind = SuggestionKind.REMINDER,
                            label = "^$token",
                            insertText = "^$token",
                            subtitle = desc
                        )
                    }
            }
        }
    }

    fun applySuggestion(
        text: String,
        span: ActiveTokenSpan,
        suggestion: QuickCaptureSuggestion
    ): Pair<String, Int> {
        val safeStart = span.startIndex.coerceIn(0, text.length)
        val safeEnd = span.endIndex.coerceIn(safeStart, text.length)
        val before = text.substring(0, safeStart)
        val after = text.substring(safeEnd)
        val needsTrailingSpace = after.isEmpty() || !after.first().isWhitespace()
        val inserted = if (needsTrailingSpace) "${suggestion.insertText} " else suggestion.insertText
        val newText = before + inserted + after
        val newCursor = before.length + inserted.length
        return newText to newCursor
    }

    fun insertTrigger(text: String, cursor: Int, trigger: String): Pair<String, Int> {
        val safeCursor = cursor.coerceIn(0, text.length)
        val before = text.substring(0, safeCursor)
        val after = text.substring(safeCursor)
        val needsLeadingSpace = before.isNotEmpty() && !before.last().isWhitespace()
        val inserted = if (needsLeadingSpace) " $trigger" else trigger
        val newText = before + inserted + after
        val newCursor = before.length + inserted.length
        return newText to newCursor
    }
}
