package com.locco.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeReviewSummaryTest {
    @Test
    fun emptyQueueDoesNotAdvertiseAReviewAction() {
        val summary = homeReviewSummary(0)

        assertFalse(summary.isVisible)
        assertEquals("", summary.description)
        assertEquals("", summary.countLabel)
    }

    @Test
    fun singularQueueUsesSingularCopyAndExactCount() {
        val summary = homeReviewSummary(1)

        assertTrue(summary.isVisible)
        assertEquals("1 item is waiting for review.", summary.description)
        assertEquals("1", summary.countLabel)
    }

    @Test
    fun cappedQueueUsesHonestOverflowLabel() {
        val summary = homeReviewSummary(101)

        assertTrue(summary.isVisible)
        assertEquals("More than 100 items are waiting for review.", summary.description)
        assertEquals("100+", summary.countLabel)
    }

    @Test
    fun negativeCountsCannotCreateAFalseReviewCard() {
        assertFalse(homeReviewSummary(-1).isVisible)
    }
}
