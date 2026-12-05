package com.locco.app

import org.json.JSONArray
import org.json.JSONObject

internal enum class CaptureClassificationMethod(val wireValue: String) {
    EXPLICIT_USER("explicit_user"),
    DETERMINISTIC_RULE("deterministic_rule"),
    STRUCTURED_SOURCE("structured_source"),
    MODEL_SUGGESTION("model_suggestion")
}

internal enum class CaptureReviewState(val wireValue: String) {
    NEEDS_REVIEW("needs_review"),
    CONFIRMED("confirmed"),
    REJECTED("rejected")
}

internal sealed interface CapturePayload {
    val kind: String
    val supportingEvidenceIds: List<String>
    fun fieldsForRust(): Array<String?>
    fun toJson(primaryEvidenceId: String): String

    data class Note(
        val body: String,
        val title: String? = null
    ) : CapturePayload {
        override val kind = "note"
        override val supportingEvidenceIds = emptyList<String>()
        override fun fieldsForRust() = arrayOf(body, title)
        override fun toJson(primaryEvidenceId: String) = JSONObject()
            .put("body", body)
            .put("title", title ?: JSONObject.NULL)
            .toString()
    }

    data class Link(
        val url: String,
        val title: String? = null
    ) : CapturePayload {
        override val kind = "link"
        override val supportingEvidenceIds = emptyList<String>()
        override fun fieldsForRust() = arrayOf(url, title)
        override fun toJson(primaryEvidenceId: String) = JSONObject()
            .put("url", url)
            .put("title", title ?: JSONObject.NULL)
            .toString()
    }

    data class Message(
        val body: String,
        val sender: String? = null,
        val conversationId: String? = null,
        val participants: List<String> = emptyList()
    ) : CapturePayload {
        override val kind = "message"
        override val supportingEvidenceIds = emptyList<String>()
        override fun fieldsForRust(): Array<String?> =
            arrayOf(body, sender, conversationId) + participants.toTypedArray()
        override fun toJson(primaryEvidenceId: String) = JSONObject()
            .put("body", body)
            .put("sender", sender ?: JSONObject.NULL)
            .put("conversation_id", conversationId ?: JSONObject.NULL)
            .put("participants", JSONArray(participants))
            .toString()
    }

    data class Document(
        val fileName: String,
        val mimeType: String,
        val contentHash: String? = null,
        val extractedText: String? = null
    ) : CapturePayload {
        override val kind = "document"
        override val supportingEvidenceIds = emptyList<String>()
        override fun fieldsForRust() = arrayOf(fileName, mimeType, contentHash, extractedText)
        override fun toJson(primaryEvidenceId: String) = JSONObject()
            .put("file_name", fileName)
            .put("mime_type", mimeType)
            .put("content_hash", contentHash ?: JSONObject.NULL)
            .put("extracted_text", extractedText ?: JSONObject.NULL)
            .toString()
    }

    data class Offer(
        val issuer: String,
        val description: String,
        val amountMinor: Long? = null,
        val currency: String? = null,
        val validFrom: Long? = null,
        val validUntil: Long? = null,
        val terms: String? = null,
        override val supportingEvidenceIds: List<String> = emptyList()
    ) : CapturePayload {
        override val kind = "offer"
        override fun fieldsForRust(): Array<String?> =
            arrayOf(
                issuer,
                description,
                amountMinor?.toString(),
                currency,
                validFrom?.toString(),
                validUntil?.toString(),
                terms
            ) + supportingEvidenceIds.toTypedArray()

        override fun toJson(primaryEvidenceId: String): String {
            val evidenceIds = JSONArray().put(primaryEvidenceId)
            supportingEvidenceIds.forEach(evidenceIds::put)
            val value = if (amountMinor != null && currency != null) {
                JSONObject().put("amount_minor", amountMinor).put("currency", currency)
            } else {
                JSONObject.NULL
            }
            return JSONObject()
                .put("issuer", issuer)
                .put("description", description)
                .put("evidence_ids", evidenceIds)
                .put("value", value)
                .put("valid_from", validFrom ?: JSONObject.NULL)
                .put("valid_until", validUntil ?: JSONObject.NULL)
                .put("terms", terms ?: JSONObject.NULL)
                .toString()
        }
    }

    companion object {
        fun fromStored(kind: String?, payloadJson: String?, primaryEvidenceId: String): CapturePayload? {
            if (kind == null) {
                require(payloadJson == null) { "Unclassified records cannot contain a payload" }
                return null
            }
            val json = JSONObject(requireNotNull(payloadJson) { "Typed capture payload is missing" })
            return when (kind) {
                "note" -> {
                    json.requireKeys(setOf("body", "title"))
                    Note(
                        body = json.requiredString("body"),
                        title = json.optionalString("title")
                    )
                }
                "link" -> {
                    json.requireKeys(setOf("url", "title"))
                    Link(
                        url = json.requiredString("url"),
                        title = json.optionalString("title")
                    )
                }
                "message" -> {
                    json.requireKeys(setOf("body", "sender", "conversation_id", "participants"))
                    val participantsJson = json.getJSONArray("participants")
                    val participants = buildList {
                        for (index in 0 until participantsJson.length()) {
                            add(participantsJson.strictString(index))
                        }
                    }
                    Message(
                        body = json.requiredString("body"),
                        sender = json.optionalString("sender"),
                        conversationId = json.optionalString("conversation_id"),
                        participants = participants
                    )
                }
                "document" -> {
                    json.requireKeys(setOf("file_name", "mime_type", "content_hash", "extracted_text"))
                    Document(
                        fileName = json.requiredString("file_name"),
                        mimeType = json.requiredString("mime_type"),
                        contentHash = json.optionalString("content_hash"),
                        extractedText = json.optionalString("extracted_text")
                    )
                }
                "offer" -> {
                    json.requireKeys(setOf("issuer", "description", "evidence_ids", "value", "valid_from", "valid_until", "terms"))
                    val evidenceJson = json.getJSONArray("evidence_ids")
                    val evidenceIds = buildList {
                        for (index in 0 until evidenceJson.length()) add(evidenceJson.strictString(index))
                    }
                    require(evidenceIds.firstOrNull() == primaryEvidenceId) {
                        "Offer payload must retain its primary evidence reference first"
                    }
                    require(evidenceIds.distinct().size == evidenceIds.size) {
                        "Offer payload contains duplicate evidence references"
                    }
                    val supporting = evidenceIds.drop(1)
                    val value = if (json.isNull("value")) null else json.getJSONObject("value").also {
                        it.requireKeys(setOf("amount_minor", "currency"))
                    }
                    Offer(
                        issuer = json.requiredString("issuer"),
                        description = json.requiredString("description"),
                        amountMinor = value?.requiredLong("amount_minor"),
                        currency = value?.requiredString("currency"),
                        validFrom = json.optionalLong("valid_from"),
                        validUntil = json.optionalLong("valid_until"),
                        terms = json.optionalString("terms"),
                        supportingEvidenceIds = supporting
                    )
                }
                else -> error("Unknown stored capture target kind: $kind")
            }
        }
    }
}

internal data class CaptureClassificationDraft(
    val evidenceId: String,
    val payload: CapturePayload?,
    val method: CaptureClassificationMethod?,
    val confidenceBasisPoints: Int?,
    val reviewState: CaptureReviewState,
    val reason: String?
) {
    val targetKind: String? get() = payload?.kind
    val payloadJson: String? get() = payload?.toJson(evidenceId)
    val supportingEvidenceIds: List<String> get() = payload?.supportingEvidenceIds.orEmpty()

    fun validateWithRust() {
        val error = NativeBridge.validateCaptureClassification(
            evidenceId = evidenceId,
            targetKind = targetKind,
            payloadFields = payload?.fieldsForRust() ?: emptyArray(),
            method = method?.wireValue,
            confidenceBasisPoints = confidenceBasisPoints ?: -1,
            reviewState = reviewState.wireValue,
            reason = reason
        )
        require(error.isEmpty()) { error }
    }

    fun toStored(
        id: String,
        revision: Int,
        createdAt: Long
    ) = StoredCaptureClassification(
        id = id,
        evidenceId = evidenceId,
        revision = revision,
        schemaVersion = 1,
        targetKind = targetKind,
        payloadJson = payloadJson,
        method = method?.wireValue,
        confidenceBasisPoints = confidenceBasisPoints,
        reviewState = reviewState,
        reason = reason,
        createdAt = createdAt,
        supportingEvidenceIds = supportingEvidenceIds,
        payload = payload
    )
}

internal data class StoredCaptureClassification(
    val id: String,
    val evidenceId: String,
    val revision: Int,
    val schemaVersion: Int,
    val targetKind: String?,
    val payloadJson: String?,
    val method: String?,
    val confidenceBasisPoints: Int?,
    val reviewState: CaptureReviewState,
    val reason: String?,
    val createdAt: Long,
    val supportingEvidenceIds: List<String>,
    val payload: CapturePayload?
)

private fun JSONObject.requireKeys(expected: Set<String>) {
    val actual = keys().asSequence().toSet()
    require(actual == expected) { "Stored capture payload fields do not match the typed schema" }
}

private fun JSONObject.requiredString(key: String): String {
    val value = get(key)
    require(value is String) { "$key must be stored as text" }
    return value
}

private fun JSONObject.optionalString(key: String): String? =
    if (!has(key) || isNull(key)) null else requiredString(key)

private fun JSONObject.requiredLong(key: String): Long {
    val value = get(key)
    require(value is Number) { "$key must be stored as an integer" }
    return value.toString().toLongOrNull()
        ?: error("$key must be stored as an exact 64-bit integer")
}

private fun JSONObject.optionalLong(key: String): Long? =
    if (!has(key) || isNull(key)) null else requiredLong(key)

private fun JSONArray.strictString(index: Int): String {
    val value = get(index)
    require(value is String) { "Array entries must be stored as text" }
    return value
}

/** A pending interpretation with the immutable evidence and acquisition provenance needed to review it. */
internal data class CaptureReviewItem(
    val classification: StoredCaptureClassification,
    val evidence: EvidenceEntry,
    val source: SourceEntry
)
