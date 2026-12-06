package com.locco.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeBridgeCaptureValidationInstrumentedTest {
    @Test
    fun rustJniAcceptsExplicitNoteAndUnclassifiedReview() {
        assertEquals(
            "",
            NativeBridge.validateCaptureClassification(
                evidenceId = "jni-note-evidence",
                targetKind = "note",
                payloadFields = arrayOf("A preserved note", null),
                method = "explicit_user",
                confidenceBasisPoints = -1,
                reviewState = "confirmed",
                reason = null
            )
        )

        assertEquals(
            "",
            NativeBridge.validateCaptureClassification(
                evidenceId = "jni-share-evidence",
                targetKind = null,
                payloadFields = emptyArray(),
                method = null,
                confidenceBasisPoints = -1,
                reviewState = "needs_review",
                reason = "Shared content has no reliable semantic type."
            )
        )
    }

    @Test
    fun rustJniAcceptsAndValidatesTypedDocumentMetadataAndFingerprint() {
        val valid = NativeBridge.validateCaptureClassification(
            evidenceId = "jni-document-evidence",
            targetKind = "document",
            payloadFields = arrayOf("invoice.txt", "text/plain", "a".repeat(64), "Invoice total: 125 PLN"),
            method = "explicit_user",
            confidenceBasisPoints = -1,
            reviewState = "confirmed",
            reason = null
        )
        assertEquals("", valid)

        val invalidName = NativeBridge.validateCaptureClassification(
            evidenceId = "jni-document-bad-name",
            targetKind = "document",
            payloadFields = arrayOf("../invoice.txt", "text/plain", "a".repeat(64), "Invoice"),
            method = "explicit_user",
            confidenceBasisPoints = -1,
            reviewState = "confirmed",
            reason = null
        )
        assertFalse(invalidName.isEmpty())

        val invalidHash = NativeBridge.validateCaptureClassification(
            evidenceId = "jni-document-bad-hash",
            targetKind = "document",
            payloadFields = arrayOf("invoice.txt", "text/plain", "not-a-hash", "Invoice"),
            method = "explicit_user",
            confidenceBasisPoints = -1,
            reviewState = "confirmed",
            reason = null
        )
        assertFalse(invalidHash.isEmpty())
    }

    @Test
    fun rustJniRejectsInvalidLinkAndUnknownDiscriminator() {
        val invalidUrl = NativeBridge.validateCaptureClassification(
            evidenceId = "jni-link-evidence",
            targetKind = "link",
            payloadFields = arrayOf("file:///etc/passwd", null),
            method = "explicit_user",
            confidenceBasisPoints = -1,
            reviewState = "confirmed",
            reason = null
        )
        assertFalse(invalidUrl.isEmpty())

        val unknownType = NativeBridge.validateCaptureClassification(
            evidenceId = "jni-unknown-evidence",
            targetKind = "everything",
            payloadFields = emptyArray(),
            method = "explicit_user",
            confidenceBasisPoints = -1,
            reviewState = "confirmed",
            reason = null
        )
        assertFalse(unknownType.isEmpty())
    }

    @Test
    fun rustJniDoesNotAllowModelSuggestionToConfirmOffer() {
        val fields = arrayOf<String?>(
            "Provider",
            "A specific offer description",
            "1299",
            "PLN",
            null,
            null,
            null
        )
        val candidate = NativeBridge.validateCaptureClassification(
            evidenceId = "jni-offer-evidence",
            targetKind = "offer",
            payloadFields = fields,
            method = "model_suggestion",
            confidenceBasisPoints = 9200,
            reviewState = "needs_review",
            reason = "Candidate requires explicit user confirmation."
        )
        assertEquals("", candidate)

        val confirmed = NativeBridge.validateCaptureClassification(
            evidenceId = "jni-offer-evidence",
            targetKind = "offer",
            payloadFields = fields,
            method = "model_suggestion",
            confidenceBasisPoints = 9200,
            reviewState = "confirmed",
            reason = null
        )
        assertFalse(confirmed.isEmpty())
    }
}
