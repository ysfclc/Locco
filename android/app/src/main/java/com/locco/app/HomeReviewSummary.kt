package com.locco.app

internal data class HomeReviewSummary(
    val isVisible: Boolean,
    val description: String,
    val countLabel: String
)

/**
 * The Home review affordance represents actual pending work, not an always-present
 * destination. The queue is read with a 101-row sentinel so 101 means 100+.
 */
internal fun homeReviewSummary(reviewCount: Int): HomeReviewSummary {
    val count = reviewCount.coerceAtLeast(0)
    return when {
        count == 0 -> HomeReviewSummary(
            isVisible = false,
            description = "",
            countLabel = ""
        )
        count > 100 -> HomeReviewSummary(
            isVisible = true,
            description = "More than 100 items are waiting for review.",
            countLabel = "100+"
        )
        count == 1 -> HomeReviewSummary(
            isVisible = true,
            description = "1 item is waiting for review.",
            countLabel = "1"
        )
        else -> HomeReviewSummary(
            isVisible = true,
            description = "$count items are waiting for review.",
            countLabel = count.toString()
        )
    }
}
