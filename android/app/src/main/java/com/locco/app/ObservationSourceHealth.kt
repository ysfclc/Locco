package com.locco.app

import android.content.Context
import android.content.SharedPreferences

internal enum class ObservationAdapter(val storageKey: String) {
    NOTIFICATIONS("notifications"),
    ACCESSIBILITY("accessibility")
}

internal enum class AdapterConnectionEvent {
    NEVER_REPORTED,
    CONNECTED,
    DISCONNECTED
}

/**
 * Non-content operational telemetry. It deliberately stores only timestamps and a
 * fixed error category; no package names, notification text, screen text or raw
 * exception messages are ever written here.
 */
internal data class ObservationAdapterHealth(
    val lastConnectedAt: Long? = null,
    val lastDisconnectedAt: Long? = null,
    val lastCallbackAt: Long? = null,
    val lastWriteSucceededAt: Long? = null,
    val lastStorageErrorAt: Long? = null
) {
    fun connectionEvent(): AdapterConnectionEvent = when {
        lastConnectedAt == null && lastDisconnectedAt == null -> AdapterConnectionEvent.NEVER_REPORTED
        lastDisconnectedAt != null && (lastConnectedAt == null || lastDisconnectedAt >= lastConnectedAt) ->
            AdapterConnectionEvent.DISCONNECTED
        else -> AdapterConnectionEvent.CONNECTED
    }

    fun hasUnresolvedStorageError(): Boolean =
        lastStorageErrorAt != null &&
            (lastWriteSucceededAt == null || lastStorageErrorAt > lastWriteSucceededAt)
}

internal object ObservationSourceHealth {
    const val PREFERENCES_FILE = "locco_observer_health_v1"
    private const val LAST_CONNECTED = "last_connected_at"
    private const val LAST_DISCONNECTED = "last_disconnected_at"
    private const val LAST_CALLBACK = "last_callback_at"
    private const val LAST_WRITE_SUCCEEDED = "last_write_succeeded_at"
    private const val LAST_STORAGE_ERROR = "last_storage_error_at"

    fun read(context: Context, adapter: ObservationAdapter): ObservationAdapterHealth {
        val prefs = preferences(context)
        val prefix = adapter.storageKey
        return ObservationAdapterHealth(
            lastConnectedAt = prefs.timestamp(prefix, LAST_CONNECTED),
            lastDisconnectedAt = prefs.timestamp(prefix, LAST_DISCONNECTED),
            lastCallbackAt = prefs.timestamp(prefix, LAST_CALLBACK),
            lastWriteSucceededAt = prefs.timestamp(prefix, LAST_WRITE_SUCCEEDED),
            lastStorageErrorAt = prefs.timestamp(prefix, LAST_STORAGE_ERROR)
        )
    }

    fun markConnected(context: Context, adapter: ObservationAdapter, at: Long = System.currentTimeMillis()) =
        writeTimestamp(context, adapter, LAST_CONNECTED, at)

    fun markDisconnected(context: Context, adapter: ObservationAdapter, at: Long = System.currentTimeMillis()) =
        writeTimestamp(context, adapter, LAST_DISCONNECTED, at)

    fun markCallbackReceived(context: Context, adapter: ObservationAdapter, at: Long = System.currentTimeMillis()) =
        writeTimestamp(context, adapter, LAST_CALLBACK, at)

    fun markWriteSucceeded(context: Context, adapter: ObservationAdapter, at: Long = System.currentTimeMillis()) =
        writeTimestamp(context, adapter, LAST_WRITE_SUCCEEDED, at)

    fun markStorageWriteFailed(context: Context, adapter: ObservationAdapter, at: Long = System.currentTimeMillis()) =
        writeTimestamp(context, adapter, LAST_STORAGE_ERROR, at)

    private fun writeTimestamp(context: Context, adapter: ObservationAdapter, field: String, at: Long) {
        require(at > 0L) { "Health timestamp must be positive" }
        preferences(context).edit()
            .putLong("${adapter.storageKey}.$field", at)
            .apply()
    }

    private fun SharedPreferences.timestamp(prefix: String, field: String): Long? =
        getLong("$prefix.$field", 0L).takeIf { it > 0L }

    private fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFERENCES_FILE, Context.MODE_PRIVATE)
}
