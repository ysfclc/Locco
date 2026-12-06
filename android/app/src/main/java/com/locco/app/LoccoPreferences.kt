package com.locco.app

import android.content.Context

internal enum class LoccoThemeMode(val storedValue: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromStoredValue(value: String?): LoccoThemeMode =
            entries.firstOrNull { it.storedValue == value } ?: SYSTEM
    }
}

internal object LoccoPreferences {
    private const val PREFERENCES_FILE = "locco_preferences"
    private const val THEME_MODE_KEY = "theme_mode"

    fun readThemeMode(context: Context): LoccoThemeMode {
        val prefs = context.getSharedPreferences(PREFERENCES_FILE, Context.MODE_PRIVATE)
        return LoccoThemeMode.fromStoredValue(prefs.getString(THEME_MODE_KEY, null))
    }

    fun writeThemeMode(context: Context, mode: LoccoThemeMode) {
        context.getSharedPreferences(PREFERENCES_FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(THEME_MODE_KEY, mode.storedValue)
            .apply()
    }
}
