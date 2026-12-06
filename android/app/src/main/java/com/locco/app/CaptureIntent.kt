package com.locco.app

/** A user-selected interpretation intent. Shared content never chooses its own semantic type. */
internal enum class CaptureIntent {
    NOTE,
    LINK,
    MESSAGE,
    UNCLASSIFIED
}

/** Creates only explicit-user classifications or an honest unclassified review record. */
internal object CaptureClassificationFactory {
    fun create(
        intent: CaptureIntent,
        evidenceId: String,
        evidenceText: String,
        sourceUrl: String?,
        title: String?,
        sender: String? = null
    ): CaptureClassificationDraft {
        val normalizedTitle = title?.trim()?.takeIf(String::isNotEmpty)
        return when (intent) {
            CaptureIntent.NOTE -> CaptureClassificationDraft(
                evidenceId = evidenceId,
                payload = CapturePayload.Note(
                    body = evidenceText,
                    title = normalizedTitle
                ),
                method = CaptureClassificationMethod.EXPLICIT_USER,
                confidenceBasisPoints = null,
                reviewState = CaptureReviewState.CONFIRMED,
                reason = null
            )
            CaptureIntent.LINK -> {
                val url = sourceUrl?.takeIf(String::isNotBlank)
                    ?: throw IllegalArgumentException("Add a valid HTTP or HTTPS URL before saving this link.")
                CaptureClassificationDraft(
                    evidenceId = evidenceId,
                    payload = CapturePayload.Link(url = url, title = normalizedTitle),
                    method = CaptureClassificationMethod.EXPLICIT_USER,
                    confidenceBasisPoints = null,
                    reviewState = CaptureReviewState.CONFIRMED,
                    reason = null
                )
            }
            CaptureIntent.MESSAGE -> CaptureClassificationDraft(
                evidenceId = evidenceId,
                payload = CapturePayload.Message(
                    body = evidenceText,
                    sender = sender?.trim()?.takeIf(String::isNotEmpty)
                ),
                method = CaptureClassificationMethod.EXPLICIT_USER,
                confidenceBasisPoints = null,
                reviewState = CaptureReviewState.CONFIRMED,
                reason = null
            )
            CaptureIntent.UNCLASSIFIED -> CaptureClassificationDraft(
                evidenceId = evidenceId,
                payload = null,
                method = null,
                confidenceBasisPoints = null,
                reviewState = CaptureReviewState.NEEDS_REVIEW,
                reason = "No semantic type has been assigned; the original evidence is awaiting review."
            )
        }
    }
}
