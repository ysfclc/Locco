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
    fun explicitLinkRequiresAValidatedSourceUrl() {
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
