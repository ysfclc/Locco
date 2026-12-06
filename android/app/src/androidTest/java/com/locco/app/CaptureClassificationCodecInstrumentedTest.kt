package com.locco.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.json.JSONObject

class CaptureClassificationCodecInstrumentedTest {
    @Test
    fun notePayloadRoundTripsWithoutDroppingOptionalTitle() {
        val payload = CapturePayload.Note("A note body", "A short title")
        val restored = CapturePayload.fromStored("note", payload.toJson("evidence-note"), "evidence-note")
        assertEquals(payload, restored)
        assertEquals(arrayOf("A note body", "A short title").toList(), restored!!.fieldsForRust().toList())
    }

    @Test
    fun documentPayloadRoundTripsWithOriginalFingerprintAndExtractedText() {
        val payload = CapturePayload.Document(
            fileName = "invoice.txt",
            mimeType = "text/plain",
            contentHash = "a".repeat(64),
            extractedText = "Invoice total: 125 PLN"
        )
        val restored = CapturePayload.fromStored("document", payload.toJson("evidence-document"), "evidence-document")
        assertEquals(payload, restored)
        assertEquals(
            listOf("invoice.txt", "text/plain", "a".repeat(64), "Invoice total: 125 PLN"),
            restored!!.fieldsForRust().toList()
        )
    }

    @Test
    fun offerPayloadKeepsPrimaryAndSupportingEvidenceInStableOrder() {
        val payload = CapturePayload.Offer(
            issuer = "Provider",
            description = "A specific offer",
            amountMinor = 1299L,
            currency = "PLN",
            validFrom = 100L,
            validUntil = 200L,
            terms = "Selected users",
            supportingEvidenceIds = listOf("evidence-support")
        )
        val json = payload.toJson("evidence-primary")
        val restored = CapturePayload.fromStored("offer", json, "evidence-primary")
        assertEquals(payload, restored)
        assertEquals(
            listOf(
                "Provider", "A specific offer", "1299", "PLN", "100", "200", "Selected users",
                "evidence-support"
            ),
            restored!!.fieldsForRust().toList()
        )
    }

    @Test
    fun unclassifiedHasNoPayloadAndUnknownOrExtraFieldsAreRejected() {
        assertNull(CapturePayload.fromStored(null, null, "evidence-unclassified"))
        assertThrows(IllegalArgumentException::class.java) {
            CapturePayload.fromStored(null, "{}", "evidence-unclassified")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CapturePayload.fromStored(
                "note",
                JSONObject().put("body", "A note").put("title", JSONObject.NULL).put("kind", "offer").toString(),
                "evidence-note"
            )
        }
    }

    @Test
    fun offerPayloadMustRetainPrimaryEvidenceAndExactIntegerAmounts() {
        val missingPrimary = JSONObject()
            .put("issuer", "Provider")
            .put("description", "A specific offer")
            .put("evidence_ids", org.json.JSONArray().put("evidence-other"))
            .put("value", JSONObject.NULL)
            .put("valid_from", JSONObject.NULL)
            .put("valid_until", JSONObject.NULL)
            .put("terms", JSONObject.NULL)
            .toString()
        assertThrows(IllegalArgumentException::class.java) {
            CapturePayload.fromStored("offer", missingPrimary, "evidence-primary")
        }

        val fractionalAmount = JSONObject()
            .put("issuer", "Provider")
            .put("description", "A specific offer")
            .put("evidence_ids", org.json.JSONArray().put("evidence-primary"))
            .put("value", JSONObject().put("amount_minor", 12.5).put("currency", "PLN"))
            .put("valid_from", JSONObject.NULL)
            .put("valid_until", JSONObject.NULL)
            .put("terms", JSONObject.NULL)
            .toString()
        assertThrows(IllegalStateException::class.java) {
            CapturePayload.fromStored("offer", fractionalAmount, "evidence-primary")
        }
    }
}
