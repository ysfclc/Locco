package com.locco.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CaptureClassificationPersistenceInstrumentedTest {
    private lateinit var context: android.content.Context
    private lateinit var databaseFile: File

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        databaseFile = context.getDatabasePath("locco_kernel.db")
        clearState()
    }

    @After
    fun tearDown() = clearState()

    @Test
    fun typedCapturePersistsAndRoundTripsThroughRustValidation() {
        val sentinel = "TYPED_CAPTURE_NOTE_SENTINEL_4f19"
        val source = SourceEntry("typed-source", "android_share", null, "Shared note", 100L)
        val evidence = EvidenceEntry("typed-evidence", source.id, sentinel, null, 101L)
        val draft = CaptureClassificationDraft(
            evidenceId = evidence.id,
            payload = CapturePayload.Note(sentinel),
            method = CaptureClassificationMethod.EXPLICIT_USER,
            confidenceBasisPoints = null,
            reviewState = CaptureReviewState.CONFIRMED,
            reason = null
        )

        val first = LoccoDatabase.create(context)
        try {
            val stored = first.storeTypedCaptureWithEvidence(source, evidence, draft)
            assertEquals(1, stored.revision)
            assertEquals("note", stored.targetKind)
            assertEquals(sentinel, (stored.payload as CapturePayload.Note).body)
            assertEquals(stored, first.readCaptureClassifications().single())
            assertEquals(mapOf(evidence.id to stored), first.readCaptureClassificationsForEvidence(listOf(evidence.id)))
            assertTrue(first.readCaptureReviewQueue().isEmpty())
        } finally {
            first.close()
        }

        assertTrue(databaseFile.exists())
        assertFalse(
            "Typed capture payload must remain encrypted at rest",
            containsBytes(databaseFile.readBytes(), sentinel.toByteArray(Charsets.UTF_8))
        )

        val reopened = LoccoDatabase.create(context)
        try {
            val restored = reopened.readCaptureClassifications().single()
            assertEquals(1, restored.revision)
            assertEquals(CapturePayload.Note(sentinel), restored.payload)
            assertEquals(evidence.id, restored.evidenceId)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun sharedDocumentPersistsItsOriginalFingerprintAndTypedTextAcrossDatabaseReopen() {
        val rawHash = "a".repeat(64)
        val sentinel = "DOCUMENT_TEXT_SENTINEL_125_PLN"
        val source = SourceEntry("document-source", "android_share_document", null, "invoice.txt", 500L)
        val evidence = EvidenceEntry("document-evidence", source.id, sentinel, rawHash, 501L)
        val draft = CaptureClassificationDraft(
            evidenceId = evidence.id,
            payload = CapturePayload.Document("invoice.txt", "text/plain", rawHash, sentinel),
            method = CaptureClassificationMethod.EXPLICIT_USER,
            confidenceBasisPoints = null,
            reviewState = CaptureReviewState.CONFIRMED,
            reason = null
        )

        val first = LoccoDatabase.create(context)
        try {
            val stored = first.storeTypedCaptureWithEvidence(source, evidence, draft)
            assertEquals("document", stored.targetKind)
            assertEquals(draft.payload, stored.payload)
            assertEquals(evidence, first.readEvidenceById(evidence.id)?.evidence)
        } finally {
            first.close()
        }

        assertFalse("Document text must remain encrypted at rest",
            containsBytes(databaseFile.readBytes(), sentinel.toByteArray(Charsets.UTF_8)))
        val reopened = LoccoDatabase.create(context)
        try {
            val restored = reopened.readCaptureClassifications().single()
            assertEquals(CapturePayload.Document("invoice.txt", "text/plain", rawHash, sentinel), restored.payload)
            assertEquals(rawHash, reopened.readEvidenceById(evidence.id)?.evidence?.contentHash)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun unclassifiedCaptureCanBeCorrectedWithoutOverwritingItsFirstRevision() {
        val source = SourceEntry("review-source", "android_share", null, "Shared text", 200L)
        val evidence = EvidenceEntry("review-evidence", source.id, "A useful sentence", null, 201L)
        val unclassified = CaptureClassificationDraft(
            evidenceId = evidence.id,
            payload = null,
            method = null,
            confidenceBasisPoints = null,
            reviewState = CaptureReviewState.NEEDS_REVIEW,
            reason = "Shared content has no reliable semantic type."
        )
        val confirmedNote = CaptureClassificationDraft(
            evidenceId = evidence.id,
            payload = CapturePayload.Note("A useful sentence"),
            method = CaptureClassificationMethod.EXPLICIT_USER,
            confidenceBasisPoints = null,
            reviewState = CaptureReviewState.CONFIRMED,
            reason = null
        )

        val db = LoccoDatabase.create(context)
        try {
            assertEquals(1, db.storeTypedCaptureWithEvidence(source, evidence, unclassified).revision)
            assertEquals(1, db.readCaptureReviewQueue().size)
            val reviewItem = db.readCaptureReviewItems().single()
            assertEquals(unclassified.reason, reviewItem.classification.reason)
            assertEquals(evidence, reviewItem.evidence)
            assertEquals(source, reviewItem.source)
            assertEquals(2, db.storeCaptureClassification(confirmedNote, 202L).revision)
            assertTrue(db.readCaptureReviewItems().isEmpty())

            val latest = db.readCaptureClassifications().single()
            assertEquals(2, latest.revision)
            assertEquals(CaptureReviewState.CONFIRMED, latest.reviewState)
            assertEquals(CapturePayload.Note("A useful sentence"), latest.payload)

            val history = db.readCaptureClassificationHistory(evidence.id)
            assertEquals(listOf(2, 1), history.map { it.revision })
            assertEquals(CaptureReviewState.NEEDS_REVIEW, history.last().reviewState)
            assertEquals("Shared content has no reliable semantic type.", history.last().reason)
        } finally {
            db.close()
        }
    }

    @Test
    fun missingSupportingEvidenceRollsBackSourceEvidenceAndClassificationTogether() {
        val source = SourceEntry("atomic-source", "android_share", null, "Potential offer", 300L)
        val evidence = EvidenceEntry("atomic-evidence", source.id, "Potential offer text", null, 301L)
        val offerCandidate = CaptureClassificationDraft(
            evidenceId = evidence.id,
            payload = CapturePayload.Offer(
                issuer = "Provider",
                description = "Potential offer",
                supportingEvidenceIds = listOf("missing-supporting-evidence")
            ),
            method = CaptureClassificationMethod.MODEL_SUGGESTION,
            confidenceBasisPoints = 9000,
            reviewState = CaptureReviewState.NEEDS_REVIEW,
            reason = "Candidate requires explicit user confirmation."
        )

        val db = LoccoDatabase.create(context)
        try {
            assertThrows(RuntimeException::class.java) {
                db.storeTypedCaptureWithEvidence(source, evidence, offerCandidate)
            }
            assertTrue(db.readSources().isEmpty())
            assertTrue(db.readEvidenceForSource(source.id).isEmpty())
            assertTrue(db.readCaptureClassifications().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun staleReviewDecisionCannotAppendOverANewerRevision() {
        val source = SourceEntry("stale-review-source", "android_share", null, "Shared content", 300L)
        val evidence = EvidenceEntry("stale-review-evidence", source.id, "A useful sentence", null, 301L)
        val unclassified = CaptureClassificationDraft(
            evidenceId = evidence.id,
            payload = null,
            method = null,
            confidenceBasisPoints = null,
            reviewState = CaptureReviewState.NEEDS_REVIEW,
            reason = "No semantic type has been assigned."
        )
        val confirmedNote = CaptureClassificationDraft(
            evidenceId = evidence.id,
            payload = CapturePayload.Note("A useful sentence"),
            method = CaptureClassificationMethod.EXPLICIT_USER,
            confidenceBasisPoints = null,
            reviewState = CaptureReviewState.CONFIRMED,
            reason = null
        )
        val staleLinkDecision = CaptureClassificationDraft(
            evidenceId = evidence.id,
            payload = CapturePayload.Link("https://example.test"),
            method = CaptureClassificationMethod.EXPLICIT_USER,
            confidenceBasisPoints = null,
            reviewState = CaptureReviewState.CONFIRMED,
            reason = null
        )

        val db = LoccoDatabase.create(context)
        try {
            assertEquals(1, db.storeTypedCaptureWithEvidence(source, evidence, unclassified).revision)
            assertEquals(2, db.storeCaptureClassification(confirmedNote, 302L).revision)
            assertThrows(IllegalStateException::class.java) {
                db.storeCaptureClassification(staleLinkDecision, 303L, expectedRevision = 1)
            }
            assertEquals(CapturePayload.Note("A useful sentence"), db.readCaptureClassifications().single().payload)
            assertEquals(CaptureReviewState.CONFIRMED, db.readCaptureClassificationsForEvidence(listOf(evidence.id)).getValue(evidence.id).reviewState)
            assertEquals(listOf(2, 1), db.readCaptureClassificationHistory(evidence.id).map { it.revision })
        } finally {
            db.close()
        }
    }


    @Test
    fun evidenceDetailReadsByStableIdAndKeepsAppendOnlyHistoryOrderedByRevision() {
        val db = LoccoDatabase.create(context)
        try {
            val source = SourceEntry("detail-source", "android_share", null, "Evidence detail", 400L)
            val evidence = EvidenceEntry("detail-evidence", source.id, null, "sha256:detail-hash", 401L)
            val unclassified = CaptureClassificationDraft(
                evidenceId = evidence.id, payload = null, method = null,
                confidenceBasisPoints = null, reviewState = CaptureReviewState.NEEDS_REVIEW,
                reason = "The original excerpt is unavailable."
            )
            db.storeTypedCaptureWithEvidence(source, evidence, unclassified)
            val confirmed = CaptureClassificationDraft(
                evidenceId = evidence.id, payload = CapturePayload.Note("User-confirmed note"),
                method = CaptureClassificationMethod.EXPLICIT_USER,
                confidenceBasisPoints = null, reviewState = CaptureReviewState.CONFIRMED, reason = null
            )
            db.storeCaptureClassification(confirmed, 402L)
            val detail = db.readEvidenceById(evidence.id)
            assertEquals(evidence, detail?.evidence)
            assertEquals(source, detail?.source)
            assertNull(db.readEvidenceById("missing-evidence-id"))
            val history = db.readCaptureClassificationHistory(evidence.id)
            assertEquals(listOf(2, 1), history.map { it.revision })
            assertEquals(CaptureReviewState.CONFIRMED, history.first().reviewState)
            assertEquals(CaptureReviewState.NEEDS_REVIEW, history.last().reviewState)
        } finally {
            db.close()
        }
    }

    @Test
    fun corpusSearchMatchesAllFieldsAndPaginatesOutsideTheInitiallyLoadedPage() {
        val db = LoccoDatabase.create(context)
        try {
            storeSearchEvidence(db, "match-excerpt", 10L, excerpt = "needle in the original body")
            storeSearchEvidence(db, "match-title", 11L, title = "Needle source title")
            storeSearchEvidence(db, "match-locator", 12L, locator = "https://example.test/needle-path")
            storeSearchEvidence(db, "match-kind", 13L, kind = "needle_source")
            repeat(5) { index ->
                storeSearchEvidence(db, "match-page-$index", 20L + index, excerpt = "needle archive item $index")
            }
            repeat(8) { index ->
                storeSearchEvidence(db, "newer-unrelated-$index", 100L + index, excerpt = "unrelated recent item")
            }
            val initialPage = db.readTimelinePage(limit = 4)
            assertTrue(initialPage.entries.none { it.evidence.id.startsWith("match-") })
            val allMatches = mutableListOf<TimelineEntry>()
            var page = db.readTimelinePage(limit = 3, query = "NEEDLE")
            allMatches.addAll(page.entries)
            while (page.nextCursor != null) {
                page = db.readTimelinePage(limit = 3, cursor = page.nextCursor, query = "needle")
                allMatches.addAll(page.entries)
            }
            assertEquals(9, allMatches.size)
            assertEquals(9, allMatches.map { it.evidence.id }.distinct().size)
            assertTrue(allMatches.any { it.evidence.id == "match-excerpt" })
            assertTrue(allMatches.any { it.evidence.id == "match-title" })
            assertTrue(allMatches.any { it.evidence.id == "match-locator" })
            assertTrue(allMatches.any { it.evidence.id == "match-kind" })
        } finally {
            db.close()
        }
    }

    private fun storeSearchEvidence(
        db: LoccoDatabase,
        id: String,
        capturedAt: Long,
        kind: String = "manual_text",
        locator: String? = null,
        title: String? = null,
        excerpt: String? = "ordinary body"
    ) {
        val source = SourceEntry("$id-source", kind, locator, title, capturedAt)
        val evidence = EvidenceEntry(id, source.id, excerpt, if (excerpt == null) "sha256:$id" else null, capturedAt)
        db.storeTypedCaptureWithEvidence(
            source,
            evidence,
            CaptureClassificationDraft(
                evidenceId = evidence.id, payload = null, method = null,
                confidenceBasisPoints = null, reviewState = CaptureReviewState.NEEDS_REVIEW,
                reason = "Stored without a semantic type."
            )
        )
    }

    private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || needle.size > haystack.size) return false
        return haystack.indices.any { start ->
            start + needle.size <= haystack.size &&
                needle.indices.all { offset -> haystack[start + offset] == needle[offset] }
        }
    }

    private fun clearState() {
        listOf(
            databaseFile,
            File(databaseFile.path + "-wal"),
            File(databaseFile.path + "-shm"),
            File(databaseFile.path + "-journal")
        ).forEach { it.delete() }
        context.getSharedPreferences("locco_database_key_v1", android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
        runCatching {
            java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                .deleteEntry("com.locco.app.database.wrap.v1")
        }
    }
}
