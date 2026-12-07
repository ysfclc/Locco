package com.locco.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextCompilerTest {
    private fun entry(
        id: String,
        title: String,
        excerpt: String,
        timestamp: Long,
        hash: String? = null,
        locator: String? = null
    ) = TimelineEntry(
        evidence = EvidenceEntry(id, "source-$id", excerpt, hash, timestamp),
        source = SourceEntry("source-$id", "shared_text", locator, title, timestamp)
    )

    @Test
    fun ranksTitleMatchesAheadOfBodyOnlyMatchesAndPreservesProvenance() {
        val bodyMatch = entry("body", "Random", "The project is about local intelligence.", 20)
        val titleMatch = entry("title", "Locco local intelligence", "A product note.", 10)

        val result = ContextCompiler.compile("local intelligence", listOf(bodyMatch, titleMatch))

        assertEquals("title", result.chunks.first().evidenceId)
        assertEquals("source-title", result.chunks.first().sourceId)
        assertTrue(result.chunks.first().matchedTerms.containsAll(listOf("local", "intelligence")))
    }

    @Test
    fun duplicateContentHashesAreIncludedOnlyOnce() {
        val first = entry("first", "Locco", "Local context retrieval", 10, hash = "same")
        val second = entry("second", "Locco", "Local context retrieval", 20, hash = "same")

        val result = ContextCompiler.compile("context retrieval", listOf(first, second))

        assertEquals(1, result.uniqueEvidenceCount)
        assertEquals(1, result.chunks.size)
        assertEquals("second", result.chunks.single().evidenceId)
    }

    @Test
    fun evidenceBudgetIsEnforcedAndOverflowIsReported() {
        val longExcerpt = "context ".repeat(1_000)
        val entries = (1..5).map { entry("id-$it", "Context $it", longExcerpt, it.toLong()) }

        val result = ContextCompiler.compile("context", entries, totalContextTokens = 128)

        assertTrue(result.estimatedEvidenceTokens <= result.evidenceTokenBudget)
        assertTrue(result.omittedEvidenceCount > 0)
    }

    @Test
    fun recordsWithoutReadableExcerptsAreNotAdmitted() {
        val withoutExcerpt = TimelineEntry(
            EvidenceEntry("hash-only", "source", null, "sha256", 1),
            SourceEntry("source", "document", null, "Context", 1)
        )

        val result = ContextCompiler.compile("context", listOf(withoutExcerpt))

        assertTrue(result.chunks.isEmpty())
        assertEquals(0, result.matchedEvidenceCount)
    }

    @Test
    fun lexicalMatchingDoesNotTreatSubstringsAsWholeWords() {
        val unrelated = entry("substring", "Party planning", "A birthday party checklist", 10)

        val result = ContextCompiler.compile("art", listOf(unrelated))

        assertTrue(result.chunks.isEmpty())
        assertEquals(0, result.matchedEvidenceCount)
    }

    @Test
    fun blankOrPunctuationOnlyQueriesAreRejected() {
        assertFalse(runCatching { ContextCompiler.compile("  ", emptyList()) }.isSuccess)
        assertFalse(runCatching { ContextCompiler.compile("!!!", emptyList()) }.isSuccess)
    }
}
