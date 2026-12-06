package com.locco.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ObservationSourceHealthInstrumentedTest {
    private lateinit var context: android.content.Context

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        context.getSharedPreferences(ObservationSourceHealth.PREFERENCES_FILE, android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @After
    fun tearDown() {
        context.getSharedPreferences(ObservationSourceHealth.PREFERENCES_FILE, android.content.Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun adapterHealthTimestampsRoundTripWithoutContentOrRawErrors() {
        ObservationSourceHealth.markConnected(context, ObservationAdapter.NOTIFICATIONS, 100L)
        ObservationSourceHealth.markCallbackReceived(context, ObservationAdapter.NOTIFICATIONS, 110L)
        ObservationSourceHealth.markStorageWriteFailed(context, ObservationAdapter.NOTIFICATIONS, 120L)

        val health = ObservationSourceHealth.read(context, ObservationAdapter.NOTIFICATIONS)
        assertEquals(100L, health.lastConnectedAt)
        assertEquals(110L, health.lastCallbackAt)
        assertEquals(120L, health.lastStorageErrorAt)
        assertTrue(health.hasUnresolvedStorageError())

        val stored = context.getSharedPreferences(
            ObservationSourceHealth.PREFERENCES_FILE,
            android.content.Context.MODE_PRIVATE
        ).all
        assertTrue(stored.isNotEmpty())
        assertTrue(stored.values.all { it is Long })
        assertFalse(stored.keys.any { it.contains("exception", ignoreCase = true) })
        assertFalse(stored.keys.any { it.contains("content", ignoreCase = true) })
    }

    @Test
    fun laterSuccessfulWriteResolvesTheVisibleStorageWarning() {
        ObservationSourceHealth.markStorageWriteFailed(context, ObservationAdapter.ACCESSIBILITY, 200L)
        ObservationSourceHealth.markWriteSucceeded(context, ObservationAdapter.ACCESSIBILITY, 201L)

        val health = ObservationSourceHealth.read(context, ObservationAdapter.ACCESSIBILITY)
        assertEquals(200L, health.lastStorageErrorAt)
        assertEquals(201L, health.lastWriteSucceededAt)
        assertFalse(health.hasUnresolvedStorageError())
    }
}
