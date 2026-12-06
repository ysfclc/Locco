package com.locco.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CaptureClassificationFactoryTest {
    @Test
    fun explicitNoteIsConfirmedAsNoteWithoutInferredConfidence() {
        val draft = CaptureClassificationFactory.create(
            intent = CaptureIntent.NOTE,
            evidenceId = "evidence-note",
            evidenceText = "A thought worth keeping",
            sourceUrl = null,
            title = "Thought"
        )

        assertEquals("note", draft.targetKind)
        assertEquals(CaptureClassificationMethod.EXPLICIT_USER, draft.method)
        assertEquals(CaptureReviewState.CONFIRMED, draft.reviewState)
        assertNull(draft.confidenceBasisPoints)
        assertEquals(CapturePayload.Note("A thought worth keeping", "Thought"), draft.payload)
    }

    @Test
    fun explicitLinkRequiresAPreparedSourceUrl() {
        assertThrows(IllegalArgumentException::class.java) {
            CaptureClassificationFactory.create(
                intent = CaptureIntent.LINK,
                evidenceId = "evidence-link",
                evidenceText = "A page",
                sourceUrl = null,
                title = null
            )
        }

        val draft = CaptureClassificationFactory.create(
            intent = CaptureIntent.LINK,
            evidenceId = "evidence-link",
            evidenceText = "A page",
            sourceUrl = "https://example.test/page",
            title = "Example"
        )
        assertEquals("link", draft.targetKind)
        assertEquals(CapturePayload.Link("https://example.test/page", "Example"), draft.payload)
        assertEquals(CaptureReviewState.CONFIRMED, draft.reviewState)
    }

    @Test
    fun explicitMessagePreservesBodyAndOnlyTheSenderTheUserSupplied() {
        val draft = CaptureClassificationFactory.create(
            intent = CaptureIntent.MESSAGE,
            evidenceId = "evidence-message",
            evidenceText = "Can we meet tomorrow?",
            sourceUrl = null,
            title = "Chat excerpt",
            sender = "  Alex  "
        )

        assertEquals("message", draft.targetKind)
        assertEquals(CaptureClassificationMethod.EXPLICIT_USER, draft.method)
        assertEquals(CaptureReviewState.CONFIRMED, draft.reviewState)
        assertEquals(
            CapturePayload.Message("Can we meet tomorrow?", sender = "Alex"),
            draft.payload
        )
    }

    @Test
    fun explicitMessageDoesNotInventSenderWhenNoneWasProvided() {
        val draft = CaptureClassificationFactory.create(
            intent = CaptureIntent.MESSAGE,
            evidenceId = "evidence-message-no-sender",
            evidenceText = "A forwarded excerpt",
            sourceUrl = null,
            title = null
        )

        assertEquals(CapturePayload.Message("A forwarded excerpt"), draft.payload)
    }

    @Test
    fun explicitDocumentPreservesFilenameMimeFingerprintAndExtractedText() {
        val hash = "a".repeat(64)
        val draft = CaptureClassificationFactory.create(
            intent = CaptureIntent.DOCUMENT, evidenceId = "evidence-document",
            evidenceText = "Invoice total: 125 PLN", sourceUrl = null, title = "invoice.txt",
            documentFileName = "invoice.txt", documentMimeType = "text/plain", documentContentHash = hash
        )
        assertEquals("document", draft.targetKind)
        assertEquals(CaptureClassificationMethod.EXPLICIT_USER, draft.method)
        assertEquals(CaptureReviewState.CONFIRMED, draft.reviewState)
        assertEquals(CapturePayload.Document("invoice.txt", "text/plain", hash, "Invoice total: 125 PLN"), draft.payload)
    }

    @Test
    fun explicitDocumentRequiresItsOriginalFileFingerprint() {
        assertThrows(IllegalArgumentException::class.java) {
            CaptureClassificationFactory.create(
                intent = CaptureIntent.DOCUMENT, evidenceId = "evidence-document",
                evidenceText = "Document text", sourceUrl = null, title = "document.txt",
                documentFileName = "document.txt", documentMimeType = "text/plain"
            )
        }
    }

    @Test
    fun unclassifiedCaptureNeverInventsASemanticTargetOrMethod() {
        val draft = CaptureClassificationFactory.create(
            intent = CaptureIntent.UNCLASSIFIED,
            evidenceId = "evidence-share",
            evidenceText = "An ordinary message, not an offer",
            sourceUrl = null,
            title = null
        )

        assertNull(draft.targetKind)
        assertNull(draft.payload)
        assertNull(draft.method)
        assertNull(draft.confidenceBasisPoints)
        assertEquals(CaptureReviewState.NEEDS_REVIEW, draft.reviewState)
        assertEquals(
            "No semantic type has been assigned; the original evidence is awaiting review.",
            draft.reason
        )
    }
}
