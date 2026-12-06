package com.locco.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObservationAdapterHealthTest {
    @Test
    fun connectionEventDoesNotInventAConnection() {
        assertEquals(
            AdapterConnectionEvent.NEVER_REPORTED,
            ObservationAdapterHealth().connectionEvent()
        )
    }

    @Test
    fun mostRecentLifecycleEventWinsWithoutClaimingCurrentConnection() {
        assertEquals(
            AdapterConnectionEvent.CONNECTED,
            ObservationAdapterHealth(lastConnectedAt = 20L, lastDisconnectedAt = 10L).connectionEvent()
        )
        assertEquals(
            AdapterConnectionEvent.DISCONNECTED,
            ObservationAdapterHealth(lastConnectedAt = 10L, lastDisconnectedAt = 20L).connectionEvent()
        )
        assertEquals(
            AdapterConnectionEvent.DISCONNECTED,
            ObservationAdapterHealth(lastConnectedAt = 20L, lastDisconnectedAt = 20L).connectionEvent()
        )
    }

    @Test
    fun storageFailureRemainsVisibleUntilALaterSuccessfulWrite() {
        assertTrue(
            ObservationAdapterHealth(lastStorageErrorAt = 20L).hasUnresolvedStorageError()
        )
        assertFalse(
            ObservationAdapterHealth(lastStorageErrorAt = 20L, lastWriteSucceededAt = 21L)
                .hasUnresolvedStorageError()
        )
        assertFalse(
            ObservationAdapterHealth(lastStorageErrorAt = 20L, lastWriteSucceededAt = 20L)
                .hasUnresolvedStorageError()
        )
    }
}
