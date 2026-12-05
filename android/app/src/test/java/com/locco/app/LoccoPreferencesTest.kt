package com.locco.app

import org.junit.Assert.assertEquals
import org.junit.Test

class LoccoPreferencesTest {
    @Test
    fun unknownThemePreferenceFallsBackToSystem() {
        assertEquals(LoccoThemeMode.SYSTEM, LoccoThemeMode.fromStoredValue(null))
        assertEquals(LoccoThemeMode.SYSTEM, LoccoThemeMode.fromStoredValue("unknown"))
    }

    @Test
    fun supportedThemePreferencesRoundTripThroughStableValues() {
        LoccoThemeMode.entries.forEach { mode ->
            assertEquals(mode, LoccoThemeMode.fromStoredValue(mode.storedValue))
        }
    }
}
