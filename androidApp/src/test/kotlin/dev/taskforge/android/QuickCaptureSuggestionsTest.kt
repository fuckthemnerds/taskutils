package dev.taskforge.android

import dev.taskforge.android.ui.QuickCaptureSuggestions
import dev.taskforge.android.ui.SuggestionKind
import dev.taskforge.core.model.ProjectItem
import dev.taskforge.core.service.MetadataBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickCaptureSuggestionsTest {

    @Test
    fun `detects tag with dots and slashes`() {
        val text = "Fix #work.v2/sub"
        val span = QuickCaptureSuggestions.detectActiveToken(text, text.length)
        assertNotNull(span)
        assertEquals(SuggestionKind.TAG, span!!.kind)
        assertEquals("#", span.trigger)
        assertEquals("work.v2/sub", span.query)
        assertEquals(4, span.startIndex)
    }

    @Test
    fun `detects plus project with dots and unclosed wikilink with spaces`() {
        val plusText = "Plan +client.portal"
        val plusSpan = QuickCaptureSuggestions.detectActiveToken(plusText, plusText.length)
        assertNotNull(plusSpan)
        assertEquals(SuggestionKind.PROJECT, plusSpan!!.kind)
        assertEquals("client.portal", plusSpan.query)

        val wikiText = "Plan [[Home Reno"
        val wikiSpan = QuickCaptureSuggestions.detectActiveToken(wikiText, wikiText.length)
        assertNotNull(wikiSpan)
        assertEquals(SuggestionKind.PROJECT, wikiSpan!!.kind)
        assertEquals("[[", wikiSpan.trigger)
        assertEquals("Home Reno", wikiSpan.query)
    }

    @Test
    fun `detects token mid-sentence at cursor`() {
        val text = "Buy milk !hi tomorrow"
        val cursor = "Buy milk !hi".length
        val span = QuickCaptureSuggestions.detectActiveToken(text, cursor)
        assertNotNull(span)
        assertEquals(SuggestionKind.PRIORITY, span!!.kind)
        assertEquals("hi", span.query)

        assertNull(QuickCaptureSuggestions.detectActiveToken("Buy milk ", "Buy milk ".length))
    }

    @Test
    fun `sorts tag and project suggestions by usage count descending`() {
        val tags = listOf(
            MetadataBucket("alpha", openCount = 1, completedCount = 1, overdueCount = 0),
            MetadataBucket("work", openCount = 8, completedCount = 4, overdueCount = 1),
            MetadataBucket("urgent", openCount = 3, completedCount = 2, overdueCount = 0)
        )
        val tagSpan = QuickCaptureSuggestions.detectActiveToken("#", 1)!!
        val tagResults = QuickCaptureSuggestions.computeSuggestions(
            span = tagSpan,
            projects = emptyList(),
            projectSummaries = emptyList(),
            tagSummaries = tags,
            contextSummaries = emptyList()
        )
        assertEquals(listOf("#work", "#urgent", "#alpha"), tagResults.map { it.label })
        assertEquals(12, tagResults.first().count)

        val projects = listOf(
            ProjectItem(id = "home-reno", name = "Home Reno", relativePath = "Projects/Home Reno.md"),
            ProjectItem(id = "work-app", name = "WorkApp", relativePath = "Projects/WorkApp.md")
        )
        val projSummaries = listOf(
            MetadataBucket("WorkApp", openCount = 5, completedCount = 2, overdueCount = 0),
            MetadataBucket("Home Reno", openCount = 10, completedCount = 5, overdueCount = 0)
        )
        val projSpan = QuickCaptureSuggestions.detectActiveToken("+", 1)!!
        val projResults = QuickCaptureSuggestions.computeSuggestions(
            span = projSpan,
            projects = projects,
            projectSummaries = projSummaries,
            tagSummaries = emptyList(),
            contextSummaries = emptyList()
        )
        assertEquals(listOf("Home Reno", "WorkApp"), projResults.map { it.label })
        assertEquals("[[Home Reno]]", projResults[0].insertText)
        assertEquals("+WorkApp", projResults[1].insertText)
    }

    @Test
    fun `applySuggestion and insertTrigger preserve cursor and spacing`() {
        val text = "Review #wo tomorrow"
        val cursor = "Review #wo".length
        val span = QuickCaptureSuggestions.detectActiveToken(text, cursor)!!
        val suggestions = QuickCaptureSuggestions.computeSuggestions(
            span = span,
            projects = emptyList(),
            projectSummaries = emptyList(),
            tagSummaries = listOf(MetadataBucket("work", 4, 1, 0)),
            contextSummaries = emptyList()
        )
        val (updated, newCursor) = QuickCaptureSuggestions.applySuggestion(text, span, suggestions.first())
        assertEquals("Review #work tomorrow", updated)
        assertTrue(newCursor == "Review #work".length)

        val (withTrigger, trigCursor) = QuickCaptureSuggestions.insertTrigger("Call mom", "Call mom".length, "@")
        assertEquals("Call mom @", withTrigger)
        assertEquals(withTrigger.length, trigCursor)
    }

    @Test
    fun `detects caret reminder trigger and returns reminder presets`() {
        val text = "Call mom ^tom"
        val span = QuickCaptureSuggestions.detectActiveToken(text, text.length)
        assertNotNull(span)
        assertEquals(SuggestionKind.REMINDER, span!!.kind)
        assertEquals("^", span.trigger)
        assertEquals("tom", span.query)

        val suggestions = QuickCaptureSuggestions.computeSuggestions(
            span = span,
            projects = emptyList(),
            projectSummaries = emptyList(),
            tagSummaries = emptyList(),
            contextSummaries = emptyList()
        )
        assertTrue(suggestions.isNotEmpty())
        assertTrue(suggestions.all { it.kind == SuggestionKind.REMINDER && it.insertText.startsWith("^tomorrow") })
    }
}
