package com.locco.app

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Settings.Secure
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private enum class ActivitySection { Sources, History }

private data class InstalledAppSource(val packageName: String, val label: String, val version: String)

@Composable
internal fun ObserverScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(LoccoNotificationObserver.OBSERVER_PREFS, Context.MODE_PRIVATE) }
    var notificationHealth by remember { mutableStateOf(ObservationSourceHealth.read(context, ObservationAdapter.NOTIFICATIONS)) }
    var accessibilityHealth by remember { mutableStateOf(ObservationSourceHealth.read(context, ObservationAdapter.ACCESSIBILITY)) }
    val healthPreferences = remember(context) {
        context.getSharedPreferences(ObservationSourceHealth.PREFERENCES_FILE, Context.MODE_PRIVATE)
    }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    DisposableEffect(healthPreferences, mainHandler) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            mainHandler.post {
                if (key == null || key.startsWith("notifications.")) {
                    notificationHealth = ObservationSourceHealth.read(context, ObservationAdapter.NOTIFICATIONS)
                }
                if (key == null || key.startsWith("accessibility.")) {
                    accessibilityHealth = ObservationSourceHealth.read(context, ObservationAdapter.ACCESSIBILITY)
                }
            }
        }
        healthPreferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { healthPreferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var section by remember { mutableStateOf(ActivitySection.History) }
    val historyListState = rememberLazyListState()
    var selected by remember {
        mutableStateOf(prefs.getStringSet(LoccoNotificationObserver.OBSERVED_PACKAGES_KEY, emptySet())?.toSet() ?: emptySet())
    }
    var events by remember { mutableStateOf(emptyList<AppObservation>()) }
    var notificationAccess by remember { mutableStateOf(notificationAccessEnabled(context)) }
    var contentCaptureEnabled by remember {
        mutableStateOf(prefs.getBoolean(LoccoNotificationObserver.CAPTURE_NOTIFICATION_CONTENT_KEY, false))
    }
    var inspectedEvent by remember { mutableStateOf<AppObservation?>(null) }
    var usageAccess by remember { mutableStateOf(UsageStatsObserver.hasAccess(context)) }
    var accessibilityAccess by remember { mutableStateOf(accessibilityServiceEnabled(context)) }
    var uiCaptureEnabled by remember {
        mutableStateOf(prefs.getBoolean(LoccoNotificationObserver.CAPTURE_UI_OBSERVATIONS_KEY, false))
    }
    var showUiDisclosure by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var choosingApps by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshedAt by remember { mutableStateOf<Long?>(null) }
    var imported by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val apps = remember(context) { discoverLaunchableApps(context.packageManager, context.packageName) }
    val labels = remember(apps) { apps.associate { it.packageName to it.label } }

    val lifecycleOwner = context as? LifecycleOwner

    // Android settings are external to Locco. Reconcile their actual grants when
    // this screen returns to the foreground, without importing history or writing data.
    DisposableEffect(lifecycleOwner, prefs) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationAccess = notificationAccessEnabled(context)
                usageAccess = UsageStatsObserver.hasAccess(context)
                accessibilityAccess = accessibilityServiceEnabled(context)
                contentCaptureEnabled = prefs.getBoolean(
                    LoccoNotificationObserver.CAPTURE_NOTIFICATION_CONTENT_KEY,
                    false
                )
                uiCaptureEnabled = prefs.getBoolean(
                    LoccoNotificationObserver.CAPTURE_UI_OBSERVATIONS_KEY,
                    false
                )
                notificationHealth = ObservationSourceHealth.read(context, ObservationAdapter.NOTIFICATIONS)
                accessibilityHealth = ObservationSourceHealth.read(context, ObservationAdapter.ACCESSIBILITY)
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }


    fun selectApp(packageName: String, enabled: Boolean) {
        selected = if (enabled) selected + packageName else selected - packageName
        prefs.edit().putStringSet(LoccoNotificationObserver.OBSERVED_PACKAGES_KEY, selected.toSet()).apply()
    }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        error = null
        val allowlist = selected.toSet()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val notifications = notificationAccessEnabled(context)
                    val usage = UsageStatsObserver.hasAccess(context)
                    val db = LoccoDatabase.create(context.applicationContext)
                    try {
                        val count = if (usage) UsageStatsObserver.collect(context, allowlist, db) else 0
                        // UsageEvents remain contextual signals; app-open/left transitions are
                        // deliberately not promoted to first-class user-facing events.
                        val rows = db.readObservations()
                            .distinctBy { it.id }
                            .sortedWith(compareByDescending<AppObservation> { it.occurredAt }.thenBy { it.id })
                            .take(100)
                        Triple(notifications, usage, count to rows)
                    } finally {
                        db.close()
                    }
                }
            }
            result.onSuccess { (notifications, usage, data) ->
                notificationAccess = notifications
                usageAccess = usage
                accessibilityAccess = accessibilityServiceEnabled(context)
                imported = data.first
                events = data.second
                refreshedAt = System.currentTimeMillis()
            }.onFailure { failure ->
                error = failure.message ?: "Locco could not read its encrypted activity history."
            }
            refreshing = false
        }
    }

    LaunchedEffect(Unit) { refresh() }
    val filteredApps = apps.filter {
        search.isBlank() || it.label.contains(search, true) || it.packageName.contains(search, true)
    }
    val selectedNames = apps.filter { it.packageName in selected }.map { it.label }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text("Activity", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Understand what Locco can observe, what it has recorded, and which sources are enabled.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TabRow(selectedTabIndex = if (section == ActivitySection.Sources) 0 else 1) {
            Tab(selected = section == ActivitySection.Sources, onClick = { section = ActivitySection.Sources }, text = { Text("Sources") })
            Tab(selected = section == ActivitySection.History, onClick = { section = ActivitySection.History }, text = { Text("History") })
        }
        when (section) {
            ActivitySection.Sources -> Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Activity overview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            refreshedAt?.let { "Last refreshed ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))}" } ?: "Not synced yet",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (refreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else Button(onClick = ::refresh) { Text("Refresh") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Metric(selected.size.toString(), "Apps", Modifier.weight(1f))
                    Metric(events.size.toString(), "Events", Modifier.weight(1f))
                    Metric(imported.toString(), "Transitions", Modifier.weight(1f))
                }
                Text(
                    "UsageEvents transitions are queried only on Refresh; the count is transitions submitted to the deduplicating store, not guaranteed new rows. Notification receipts arrive separately when Android delivers them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text("Adapter activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        AdapterHealthCard("Notification listener", notificationHealth)
        AdapterHealthCard("Accessibility observer", accessibilityHealth)

        Text("Connect Android signals", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        PermissionCard(
            "App activity",
            "App visibility context for selected apps. These transitions are not shown as standalone events because they do not reveal what happened inside the app.",
            usageAccess,
            if (usageAccess) "Enabled" else "Permission needed",
            if (usageAccess) "Manage" else "Enable"
        ) {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        PermissionCard(
            "Notification receipts",
            "Receive notification events from selected apps when Android delivers them.",
            notificationAccess,
            if (notificationAccess) "Enabled" else "Permission needed",
            if (notificationAccess) "Manage" else "Enable"
        ) {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        PermissionCard(
            "Visible screen and interaction access",
            "Android may expose visible, accessible UI labels and screen/control events for selected apps. Locco does not take screenshots, read typed/password fields, or perform actions.",
            accessibilityAccess,
            if (accessibilityAccess) "System access enabled" else "Permission needed",
            if (accessibilityAccess) "Manage" else "Open settings"
        ) {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Capture notification content", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (contentCaptureEnabled) "Enabled for selected apps" else "Metadata only",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = contentCaptureEnabled,
                        onCheckedChange = { enabled ->
                            contentCaptureEnabled = enabled
                            prefs.edit()
                                .putBoolean(LoccoNotificationObserver.CAPTURE_NOTIFICATION_CONTENT_KEY, enabled)
                                .apply()
                        }
                    )
                }
                Text(
                    "When enabled, Locco stores the title and message excerpt Android exposes for selected apps. " +
                        "Obvious one-time codes, credential-like values and payment-card-like numbers are filtered, " +
                        "but no automatic filter is perfect. Captured content stays in encrypted local storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Capture visible UI evidence", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                !uiCaptureEnabled -> "Off · no screen text is stored"
                                !accessibilityAccess -> "Consent saved · Android service still needs enabling"
                                selected.isEmpty() -> "Enabled · choose apps to observe"
                                else -> "Enabled for selected apps only"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiCaptureEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                showUiDisclosure = true
                            } else {
                                uiCaptureEnabled = false
                                prefs.edit()
                                    .putBoolean(LoccoNotificationObserver.CAPTURE_UI_OBSERVATIONS_KEY, false)
                                    .apply()
                            }
                        }
                    )
                }
                Text(
                    "With your separate consent and Android's Accessibility permission, Locco stores bounded text labels " +
                        "and screen, click or scroll events that selected apps expose to Android. It never records typed " +
                        "or password-field contents, keyboard text changes, screenshots or app-private data. Some screens " +
                        "will be unavailable or incomplete. Events stay in encrypted local storage; Locco does not tap or " +
                        "control other apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (uiCaptureEnabled && !accessibilityAccess) {
                    TextButton(
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) { Text("Enable Locco in Android settings") }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Your selected apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (selectedNames.isEmpty()) "Nothing is observed until you choose apps."
                    else selectedNames.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
            TextButton(onClick = { choosingApps = !choosingApps }) {
                Text(if (choosingApps) "Done" else "Choose apps")
            }
        }
        if (choosingApps) {
            OutlinedTextField(
                value = search, onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Find an installed app") }
            )
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                if (filteredApps.isEmpty()) {
                    Text("No matching launchable apps found.", Modifier.padding(16.dp))
                } else {
                    Column {
                        filteredApps.forEachIndexed { index, app ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            ListItem(
                                headlineContent = { Text(app.label, maxLines = 1) },
                                supportingContent = { Text(app.version, style = MaterialTheme.typography.bodySmall) },
                                trailingContent = {
                                    Switch(checked = app.packageName in selected, onCheckedChange = { selectApp(app.packageName, it) })
                                }
                            )
                        }
                    }
                }
            }
            Text(
                "Selection stays on this device. Turning an app off stops future collection; existing history is kept.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

            }
            ActivitySection.History -> Column(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Recent activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${events.size} signals loaded", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (refreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else OutlinedButton(onClick = ::refresh) { Text("Refresh") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (events.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (refreshing) {
                    CircularProgressIndicator()
                } else {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(if (selected.isEmpty()) "No sources selected yet" else "No observed signals yet", fontWeight = FontWeight.SemiBold)
                            Text(
                                if (selected.isEmpty()) "Open Sources to choose apps and enable the Android signals you want to collect."
                                else "Use a selected app and wait for a notification, or an accessible screen event. App visibility transitions are retained as context, not displayed as standalone events.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (selected.isEmpty()) Button(onClick = { section = ActivitySection.Sources }) { Text("Configure sources") }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = historyListState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 18.dp)
            ) {
                items(events, key = { it.id }) { event ->
                    ActivityCard(event, labels[event.sourcePackage] ?: event.sourcePackage) { inspectedEvent = event }
                }
            }
        }
            }
        }
    }

    inspectedEvent?.let { event ->
        val title = when (event.eventType) {
            "notification_posted" -> "Notification received"
            "app_foregrounded" -> "App became visible"
            "app_backgrounded" -> "App left foreground"
            "screen_state_changed" -> "Screen state observed"
            "control_clicked" -> "Accessible control clicked"
            "container_scrolled" -> "Accessible container scrolled"
            else -> event.eventType.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
        AlertDialog(
            onDismissRequest = { inspectedEvent = null },
            title = { Text(title) },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EventDetailLine("Source app", labels[event.sourcePackage] ?: event.sourcePackage)
                    EventDetailLine("Package", event.sourcePackage)
                    EventDetailLine("Occurred", DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.MEDIUM).format(Date(event.occurredAt)))
                    EventDetailLine("Received by Locco", DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.MEDIUM).format(Date(event.receivedAt)))
                    EventDetailLine("Acquisition method", event.acquisitionMethod)
                    event.category?.let { EventDetailLine("Notification category", it) }
                    when {
                        event.eventType == "notification_posted" -> {
                            if (event.contentTitle == null && event.contentText == null) {
                                Text(
                                    "This event contains metadata only. Notification content capture was off when it arrived; Locco cannot reconstruct older notification text.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text("Captured notification title", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(event.contentTitle ?: "No title exposed by Android", style = MaterialTheme.typography.bodyMedium)
                                Text("Captured notification text", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(event.contentText ?: "No message text exposed by Android", style = MaterialTheme.typography.bodyMedium)
                                event.contentHash?.let { EventDetailLine("Captured content SHA-256", it) }
                            }
                        }
                        event.acquisitionMethod == "android_accessibility_service" -> {
                            EventDetailLine("Accessible window class", event.screenClass ?: "Not exposed by Android")
                            EventDetailLine("Observed control", event.targetLabel ?: "No safe accessible label exposed")
                            EventDetailLine("Control class", event.targetClass ?: "Not exposed by Android")
                            EventDetailLine("Snapshot coverage", event.snapshotStatus ?: "Unknown")
                            Text("Accessible UI labels", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                event.contentText ?: when (event.snapshotStatus) {
                                    "unavailable" -> "Android did not expose an accessible text hierarchy for this event."
                                    else -> "No safe visible labels remained after filtering."
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            event.contentHash?.let { EventDetailLine("Accessible snapshot SHA-256", it) }
                            Text(
                                when (event.eventType) {
                                    "control_clicked" -> "Android exposed a click event for an accessible control. This does not prove that the app accepted a request or completed a transaction."
                                    "container_scrolled" -> "Android exposed a scroll event for an accessible container. The resulting app state is not assumed."
                                    else -> "Android exposed a window-state change. This is not a screenshot or proof that the app completed an action."
                                } + " The hierarchy is best-effort and may omit content, custom-rendered surfaces or secure screens.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        else -> {
                            Text(
                                "Android UsageEvents exposed only an app visibility transition. It did not expose the screen contents or an action you took.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    EventDetailLine("Fields withheld or redacted", event.redactedFields)
                    EventDetailLine("Event ID", event.id)
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectedEvent = null }) { Text("Close") }
            }
        )
    }

    if (showUiDisclosure) {
        AlertDialog(
            onDismissRequest = { showUiDisclosure = false },
            title = { Text("Before enabling visible UI capture") },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Locco can receive visible, accessible text labels and screen, click or scroll events from apps you select. " +
                            "The accessible hierarchy can include messages or other on-screen information exposed by those apps."
                    )
                    Text(
                        "Locco excludes password and editable fields and does not subscribe to typed-text changes. " +
                            "It does not take screenshots, bypass app security, read private app databases, tap controls or perform actions."
                    )
                    Text(
                        "Accessibility data may be incomplete or unavailable for secure and custom-rendered screens. " +
                            "The information Locco does receive is stored in its encrypted local database; this feature does not send it to a cloud service."
                    )
                    Text(
                        "This consent is separate from enabling Locco in Android Accessibility settings. You can turn capture off here or revoke the Android service at any time."
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        prefs.edit()
                            .putInt(
                                LoccoNotificationObserver.UI_DISCLOSURE_VERSION_KEY,
                                LoccoNotificationObserver.UI_DISCLOSURE_VERSION
                            )
                            .putBoolean(LoccoNotificationObserver.CAPTURE_UI_OBSERVATIONS_KEY, true)
                            .apply()
                        uiCaptureEnabled = true
                        showUiDisclosure = false
                    }
                ) { Text("I understand and enable capture") }
            },
            dismissButton = {
                TextButton(onClick = { showUiDisclosure = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AdapterHealthCard(title: String, health: ObservationAdapterHealth) {
    val connection = when (health.connectionEvent()) {
        AdapterConnectionEvent.NEVER_REPORTED -> "No connection callback recorded"
        AdapterConnectionEvent.CONNECTED -> "Last lifecycle event: connected"
        AdapterConnectionEvent.DISCONNECTED -> "Last lifecycle event: disconnected"
    }
    val connectionAt = when (health.connectionEvent()) {
        AdapterConnectionEvent.NEVER_REPORTED -> null
        AdapterConnectionEvent.CONNECTED -> health.lastConnectedAt
        AdapterConnectionEvent.DISCONNECTED -> health.lastDisconnectedAt
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            EventDetailLine("Connection history", connectionAt?.let {
                "$connection · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))}"
            } ?: connection)
            EventDetailLine("Last callback received", health.lastCallbackAt?.let {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
            } ?: "No callback recorded yet")
            EventDetailLine("Last storage write completed", health.lastWriteSucceededAt?.let {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
            } ?: "No successful write recorded yet")
            if (health.hasUnresolvedStorageError()) {
                Text(
                    "A storage write failed at ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(requireNotNull(health.lastStorageErrorAt)))}. A later successful write will clear this warning.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun Metric(value: String, label: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PermissionCard(
    title: String, detail: String, enabled: Boolean, status: String, action: String, onAction: () -> Unit
) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Surface(
                    color = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(status, Modifier.padding(horizontal = 9.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) { Text(action) }
        }
    }
}

@Composable
private fun ActivityCard(event: AppObservation, appName: String, onClick: () -> Unit) {
    val title = when (event.eventType) {
        "app_foregrounded" -> "App became visible"
        "app_backgrounded" -> "App left foreground"
        "notification_posted" -> if (event.contentText != null || event.contentTitle != null) "Notification received · content captured" else "Notification received · metadata only"
        "screen_state_changed" -> "Screen state observed"
        "control_clicked" -> "Accessible control clicked"
        "container_scrolled" -> "Accessible container scrolled"
        else -> event.eventType.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
    val method = when (event.acquisitionMethod) {
        "android_usage_events" -> "Android UsageEvents"
        "android_notification_listener" -> "Android notification listener"
        "android_accessibility_service" -> "Android Accessibility service"
        else -> event.acquisitionMethod.replace('_', ' ')
    }
    val secondary = event.targetLabel ?: event.screenClass ?: event.category ?: event.snapshotStatus?.let { "Snapshot $it" } ?: "No extra details"
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.fillMaxWidth().padding(13.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Surface(Modifier.size(38.dp), color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                Box(contentAlignment = Alignment.Center) {
                    Text(appName.firstOrNull()?.uppercase() ?: "•", fontWeight = FontWeight.SemiBold)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(appName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "$method · $secondary",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(event.occurredAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Tap to inspect event and captured evidence", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun EventDetailLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun accessibilityServiceEnabled(context: Context): Boolean {
    val enabled = Secure.getString(
        context.contentResolver,
        Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val expected = ComponentName(context, LoccoAccessibilityObserver::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
}

private fun discoverLaunchableApps(packageManager: PackageManager, ownPackage: String): List<InstalledAppSource> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packageManager.queryIntentActivities(intent, 0).mapNotNull { resolve ->
        val packageName = resolve.activityInfo?.packageName ?: return@mapNotNull null
        if (packageName == ownPackage) return@mapNotNull null
        val appInfo = resolve.activityInfo.applicationInfo
        val label = runCatching { appInfo.loadLabel(packageManager).toString() }.getOrDefault(packageName)
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName?.takeIf { it.isNotBlank() } ?: "Version unknown"
        }.getOrDefault("Version unavailable")
        InstalledAppSource(packageName, label, version)
    }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
}

private fun notificationAccessEnabled(context: Context): Boolean {
    val enabled = Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
    val expected = ComponentName(context, LoccoNotificationObserver::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
}
