package com.locco.app

import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Deterministic, provenance-preserving retrieval and context assembly.
 *
 * This is not an LLM and does not produce answers. It selects bounded evidence
 * records for a later inference call while retaining the source locator and ID.
 */
internal object ContextCompiler {
    private const val EVIDENCE_BUDGET_RATIO = 0.55
    private const val MAX_QUERY_BYTES = 512
    private const val MAX_EXCERPT_CHARS = 1_200
    private const val MAX_INCLUDED_CHUNKS = 20

    fun compile(
        query: String,
        candidates: List<TimelineEntry>,
        totalContextTokens: Int = 4_096
    ): ContextCompilation {
        require(query.toByteArray(StandardCharsets.UTF_8).size <= MAX_QUERY_BYTES) {
            "Context query is limited to 512 UTF-8 bytes."
        }
        require(totalContextTokens >= 128) { "Context budget must be at least 128 tokens." }
        val normalized = query.trim().lowercase(Locale.ROOT)
        require(normalized.isNotEmpty()) { "Enter a question or topic to prepare context." }

        val terms = TOKEN_REGEX.findAll(normalized).map { it.value }.toSet()
        require(terms.isNotEmpty()) { "Use at least one searchable word in the query." }

        val evidenceBudget = (totalContextTokens * EVIDENCE_BUDGET_RATIO).toInt()
        val unique = linkedMapOf<String, TimelineEntry>()
        candidates.forEach { entry ->
            val key = entry.evidence.contentHash?.takeIf(String::isNotBlank) ?: entry.evidence.id
            val existing = unique[key]
            if (existing == null || entry.evidence.capturedAt > existing.evidence.capturedAt) {
                unique[key] = entry
            }
        }

        val ranked = unique.values.mapNotNull { entry ->
            val excerpt = entry.evidence.excerpt?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val body = excerpt.lowercase(Locale.ROOT)
            val titleTerms = termsIn(entry.source.title.orEmpty())
            val locatorTerms = termsIn(entry.source.locator.orEmpty())
            val bodyTerms = termsIn(body)
            val sourceKindTerms = termsIn(entry.source.kind)
            val matched = terms.filter { term ->
                term in titleTerms || term in locatorTerms || term in bodyTerms || term in sourceKindTerms
            }.toSet()
            if (matched.isEmpty()) return@mapNotNull null
            val score = matched.sumOf { term ->
                (if (term in titleTerms) 7 else 0) +
                    (if (term in locatorTerms) 5 else 0) +
                    (if (term in bodyTerms) 2 else 0) +
                    (if (term in sourceKindTerms) 1 else 0)
            } + if (body.contains(normalized)) 8 else 0
            RankedEvidence(entry, excerpt.take(MAX_EXCERPT_CHARS), matched, score)
        }.sortedWith(
            compareByDescending<RankedEvidence> { it.score }
                .thenByDescending { it.entry.evidence.capturedAt }
                .thenBy { it.entry.evidence.id }
        )

        val included = mutableListOf<ContextChunk>()
        var usedTokens = 0
        var omittedForBudget = 0
        for (candidate in ranked) {
            if (included.size >= MAX_INCLUDED_CHUNKS) {
                omittedForBudget += 1
                continue
            }
            val estimated = estimateTokens(candidate.excerpt) +
                estimateTokens(candidate.entry.source.title.orEmpty()) + 32
            if (usedTokens + estimated > evidenceBudget) {
                omittedForBudget += 1
                continue
            }
            included += ContextChunk(
                evidenceId = candidate.entry.evidence.id,
                sourceId = candidate.entry.source.id,
                sourceTitle = candidate.entry.source.title ?: candidate.entry.source.kind,
                sourceKind = candidate.entry.source.kind,
                sourceLocator = candidate.entry.source.locator,
                capturedAt = candidate.entry.evidence.capturedAt,
                excerpt = candidate.excerpt,
                matchedTerms = candidate.matchedTerms.sorted(),
                relevanceScore = candidate.score,
                estimatedTokens = estimated
            )
            usedTokens += estimated
        }

        return ContextCompilation(
            query = query.trim(),
            chunks = included,
            scannedEvidenceCount = candidates.size,
            uniqueEvidenceCount = unique.size,
            matchedEvidenceCount = ranked.size,
            omittedEvidenceCount = omittedForBudget,
            evidenceTokenBudget = evidenceBudget,
            estimatedEvidenceTokens = usedTokens
        )
    }

    private fun termsIn(value: String): Set<String> =
        TOKEN_REGEX.findAll(value.lowercase(Locale.ROOT)).map { it.value }.toSet()

    private fun estimateTokens(value: String): Int =
        ((value.toByteArray(StandardCharsets.UTF_8).size + 3) / 4).coerceAtLeast(1)

    private data class RankedEvidence(
        val entry: TimelineEntry,
        val excerpt: String,
        val matchedTerms: Set<String>,
        val score: Int
    )

    private val TOKEN_REGEX = Regex("[\\p{L}\\p{N}]{2,}")
}

internal data class ContextCompilation(
    val query: String,
    val chunks: List<ContextChunk>,
    val scannedEvidenceCount: Int,
    val uniqueEvidenceCount: Int,
    val matchedEvidenceCount: Int,
    val omittedEvidenceCount: Int,
    val evidenceTokenBudget: Int,
    val estimatedEvidenceTokens: Int
)

internal data class ContextChunk(
    val evidenceId: String,
    val sourceId: String,
    val sourceTitle: String,
    val sourceKind: String,
    val sourceLocator: String?,
    val capturedAt: Long,
    val excerpt: String,
    val matchedTerms: List<String>,
    val relevanceScore: Int,
    val estimatedTokens: Int
)
