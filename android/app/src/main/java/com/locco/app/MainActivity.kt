package com.locco.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.text.DateFormat
import java.util.Date
import java.util.UUID

// Kept for the legacy session kernel and encrypted-store compatibility tests.
internal data class Note(val id: String, val text: String, val time: Long)
internal data class Session(val id: String, val title: String, val time: Long, val notes: List<Note>)

internal data class SharedCapture(val token: String, val text: String, val title: String?, val error: String? = null)
private enum class LoccoTab { Home, Capture, Library, Observe }

class MainActivity : ComponentActivity() {
    private var incomingCapture by mutableStateOf<SharedCapture?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingCapture = parseSharedText(intent)
        setContent { LoccoCore(incomingCapture) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingCapture = parseSharedText(intent)
    }

    private fun parseSharedText(intent: Intent?): SharedCapture? {
        if (intent == null) return null
        return SharedCaptureParser.parse(
            action = intent.action,
            mimeType = intent.type,
            sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
            subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT),
            fallbackTitle = intent.getCharSequenceExtra(Intent.EXTRA_TITLE),
            token = UUID.randomUUID().toString()
        )
    }
}

@Composable
private fun LoccoCore(sharedCapture: SharedCapture?) {
    val context = LocalContext.current
    val databaseResult = remember(context) { runCatching { LoccoDatabase.create(context.applicationContext) } }
    val database = databaseResult.getOrNull()
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(LoccoTab.Home) }
    var captureText by remember { mutableStateOf("") }
    var captureTitle by remember { mutableStateOf("") }
    var captureLocator by remember { mutableStateOf("") }
    var captureKind by remember { mutableStateOf("manual_text") }
    var showCaptureDetails by remember { mutableStateOf(false) }
    var captureError by remember { mutableStateOf<String?>(null) }
    var captureNotice by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    var timeline by remember { mutableStateOf<List<TimelineEntry>>(emptyList()) }
    var nextCursor by remember { mutableStateOf<TimelineCursor?>(null) }
    var sessions by remember { mutableStateOf<List<Session>>(emptyList()) }
    var activeSessionId by remember { mutableStateOf<String?>(null) }
    var sessionError by remember { mutableStateOf<String?>(null) }
    val activeSession = sessions.firstOrNull { it.id == activeSessionId }
    var isTimelineLoading by remember { mutableStateOf(false) }
    var timelineError by remember { mutableStateOf<String?>(null) }
    var storageError by remember { mutableStateOf(databaseResult.exceptionOrNull()?.message) }

    DisposableEffect(database) {
        onDispose { runCatching { database?.close() } }
    }

    LaunchedEffect(sharedCapture?.token) {
        sharedCapture?.let { incoming ->
            selectedTab = LoccoTab.Capture
            captureError = incoming.error
            captureNotice = if (incoming.error == null) "Shared text received. Review it before saving." else null
            if (incoming.error == null) {
                captureText = incoming.text
                captureTitle = incoming.title.orEmpty()
                captureLocator = ""
                captureKind = "shared_text"
                showCaptureDetails = incoming.title != null
            } else {
                captureText = ""
            }
        }
    }

    fun createSession() {
        val db = database ?: return
        if (storageError != null || isSaving) return
        val session = Session(UUID.randomUUID().toString(), "New session", System.currentTimeMillis(), emptyList())
        scope.launch {
            isSaving = true
            sessionError = null
            val result = withContext(Dispatchers.IO) { runCatching { db.insertSession(session) } }
            result.onSuccess {
                sessions = (sessions + session).sortedWith(compareByDescending<Session> { it.time }.thenBy { it.id })
                activeSessionId = session.id
                selectedTab = LoccoTab.Capture
                captureNotice = "Session created. Add your first note below."
            }.onFailure { failure ->
                sessionError = failure.message ?: "Locco could not create this session."
            }
            isSaving = false
        }
    }
    fun reloadTimeline() {
        val db = database ?: return
        if (isTimelineLoading) return
        scope.launch {
            isTimelineLoading = true
            val result = withContext(Dispatchers.IO) { runCatching { db.readTimelinePage(limit = 40) } }
            result.onSuccess { page ->
                timeline = page.entries
                nextCursor = page.nextCursor
                timelineError = null
                storageError = null
            }.onFailure { failure ->
                val message = failure.message ?: "Locco could not read its encrypted timeline."
                timelineError = message
                storageError = message
            }
            isTimelineLoading = false
        }
    }

    fun loadOlder() {
        val db = database ?: return
        val cursor = nextCursor ?: return
        if (isTimelineLoading) return
        scope.launch {
            isTimelineLoading = true
            val result = withContext(Dispatchers.IO) { runCatching { db.readTimelinePage(40, cursor) } }
            result.onSuccess { page ->
                timeline = timeline + page.entries
                nextCursor = page.nextCursor
                timelineError = null
            }.onFailure { failure ->
                timelineError = failure.message ?: "Locco could not load the next timeline page."
            }
            isTimelineLoading = false
        }
    }

    fun saveCapture() {
        val db = database
        if (db == null || storageError != null || isSaving) return
        if (captureText.isBlank()) {
            captureError = "Add some text before saving."
            return
        }
        val capturedAt = System.currentTimeMillis()
        val nextSession = SessionKernel.capture(
            current = activeSession,
            text = captureText,
            timestamp = capturedAt,
            noteId = UUID.randomUUID().toString(),
            sessionId = UUID.randomUUID().toString()
        ) ?: run {
            captureError = "Add some text before saving."
            return
        }
        val note = nextSession.notes.last()
        val prepared = runCatching {
            CaptureKernel.prepare(
                text = note.text,
                title = captureTitle,
                locator = captureLocator,
                capturedAt = capturedAt,
                sourceId = UUID.randomUUID().toString(),
                evidenceId = UUID.randomUUID().toString(),
                sourceKind = captureKind
            )
        }.getOrElse { failure ->
            captureError = failure.message ?: "This content could not be captured."
            return
        } ?: run {
            captureError = "Add some text before saving."
            return
        }

        scope.launch {
            isSaving = true
            captureError = null
            sessionError = null
            val result = withContext(Dispatchers.IO) {
                runCatching { db.storeSessionNoteWithEvidence(nextSession, note, prepared.source, prepared.evidence) }
            }
            result.onSuccess {
                sessions = (sessions.filterNot { it.id == nextSession.id } + nextSession)
                    .sortedWith(compareByDescending<Session> { it.time }.thenBy { it.id })
                activeSessionId = nextSession.id
                captureText = ""
                captureTitle = ""
                captureLocator = ""
                captureKind = "manual_text"
                showCaptureDetails = false
                captureNotice = "Saved. Your original text is linked to its source."
                selectedTab = LoccoTab.Capture
                val pageResult = withContext(Dispatchers.IO) { runCatching { db.readTimelinePage(limit = 40) } }
                pageResult.onSuccess { page ->
                    timeline = page.entries
                    nextCursor = page.nextCursor
                    timelineError = null
                }.onFailure { failure ->
                    timelineError = failure.message ?: "The note was saved, but the evidence timeline could not be refreshed."
                }
            }.onFailure { failure ->
                captureError = failure.message ?: "Locco could not save this note and its evidence."
            }
            isSaving = false
        }
    }
    LaunchedEffect(database) {
        reloadTimeline()
        val db = database ?: return@LaunchedEffect
        val result = withContext(Dispatchers.IO) { runCatching { db.readSessions() } }
        result.onSuccess { loaded ->
            sessions = loaded
            if (activeSessionId == null) activeSessionId = loaded.firstOrNull()?.id
            sessionError = null
        }.onFailure { failure ->
            sessionError = failure.message ?: "Locco could not read saved sessions."
        }
    }

    LoccoTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Locco", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge)
                        Text(
                            when (selectedTab) {
                                LoccoTab.Home -> "Your space"
                                LoccoTab.Capture -> "Add something to Locco"
                                LoccoTab.Library -> "Saved"
                                LoccoTab.Observe -> "Activity"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (selectedTab == LoccoTab.Capture) {
                        TextButton(onClick = { selectedTab = LoccoTab.Home }) { Text("Cancel") }
                    } else {
                        FilledTonalButton(onClick = { selectedTab = LoccoTab.Capture }, enabled = !isSaving) {
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(R.drawable.locco_add), contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Capture")
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (selectedTab) {
                        LoccoTab.Capture -> CaptureScreen(
                            activeSession = activeSession,
                            text = captureText,
                            onTextChange = {
                                if (it.toByteArray(StandardCharsets.UTF_8).size <= CaptureKernel.MAX_CONTENT_BYTES) {
                                    captureText = it
                                    captureError = null
                                } else captureError = "Capture text is limited to 64 KiB."
                            },
                            title = captureTitle,
                            onTitleChange = { captureTitle = it; captureError = null },
                            locator = captureLocator,
                            onLocatorChange = { captureLocator = it; captureError = null },
                            sourceKind = captureKind,
                            showDetails = showCaptureDetails,
                            onToggleDetails = { showCaptureDetails = !showCaptureDetails },
                            notice = captureNotice,
                            error = captureError ?: storageError,
                            sessionError = sessionError,
                            isSaving = isSaving,
                            onSave = ::saveCapture,
                            onOpenSessions = { selectedTab = LoccoTab.Library },
                            onViewTimeline = { selectedTab = LoccoTab.Home }
                        )
                        LoccoTab.Home -> TimelineScreen(
                            entries = timeline,
                            isLoading = isTimelineLoading,
                            error = timelineError ?: storageError,
                            hasMore = nextCursor != null,
                            onRefresh = ::reloadTimeline,
                            onLoadOlder = ::loadOlder
                        )
                        LoccoTab.Library -> SessionLibraryScreen(
                            sessions = sessions,
                            error = sessionError,
                            onOpen = { session -> activeSessionId = session.id; selectedTab = LoccoTab.Capture },
                            onNew = ::createSession
                        )
                        LoccoTab.Observe -> ObserverScreen()
                    }
                }
                if (selectedTab != LoccoTab.Capture) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface) {
                        NavigationBarItem(
                            selected = selectedTab == LoccoTab.Home,
                            onClick = { selectedTab = LoccoTab.Home },
                            icon = { Icon(painterResource(R.drawable.locco_nav_home), contentDescription = null) },
                            label = { Text("Home") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == LoccoTab.Library,
                            onClick = { selectedTab = LoccoTab.Library },
                            icon = { Icon(painterResource(R.drawable.locco_nav_saved), contentDescription = null) },
                            label = { Text("Saved") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == LoccoTab.Observe,
                            onClick = { selectedTab = LoccoTab.Observe },
                            icon = { Icon(painterResource(R.drawable.locco_nav_activity), contentDescription = null) },
                            label = { Text("Activity") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptureScreen(
    activeSession: Session?,
    text: String,
    onTextChange: (String) -> Unit,
    title: String,
    onTitleChange: (String) -> Unit,
    locator: String,
    onLocatorChange: (String) -> Unit,
    sourceKind: String,
    showDetails: Boolean,
    onToggleDetails: () -> Unit,
    notice: String?,
    error: String?,
    sessionError: String?,
    isSaving: Boolean,
    onSave: () -> Unit,
    onOpenSessions: () -> Unit,
    onViewTimeline: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Add to Locco", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineLarge)
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Saving to", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    Text(activeSession?.title ?: "A new saved group", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
                }
                TextButton(onClick = onOpenSessions) { Text("Change") }
            }
        }
        Text("Write a thought, save a link, or review something shared from another app. Nothing is stored until you save it.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        if (sourceKind == "shared_text" && notice != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text(notice, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        } else if (notice != null) {
            Text(notice, color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedTextField(
            value = text, onValueChange = onTextChange, modifier = Modifier.fillMaxWidth(),
            label = { Text("What do you want to keep?") }, placeholder = { Text("Paste a message, link or write a thought…") },
            minLines = 5, maxLines = 12
        )
        TextButton(onClick = onToggleDetails, modifier = Modifier.align(Alignment.Start)) {
            Text(if (showDetails) "Hide source details" else "Add source details")
        }
        if (showDetails) {
            OutlinedTextField(
                value = title, onValueChange = onTitleChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Source title") }, placeholder = { Text("Where did this come from?") }
            )
            OutlinedTextField(
                value = locator, onValueChange = onLocatorChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Source link") }, placeholder = { Text("https://…") }
            )
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (sessionError != null) Text(sessionError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onViewTimeline) { Text("View recent captures") }
            Spacer(Modifier.weight(1f))
            Button(onClick = onSave, enabled = text.isNotBlank() && !isSaving && error == null) {
                Text(if (isSaving) "Saving…" else "Save to Locco")
            }
        }
        Text("Your original text stays linked to its source.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}
@Composable
private fun TimelineScreen(
    entries: List<TimelineEntry>,
    isLoading: Boolean,
    error: String?,
    hasMore: Boolean,
    onRefresh: () -> Unit,
    onLoadOlder: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Recent captures", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall)
                Text("Your saved notes and source evidence", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onRefresh, enabled = !isLoading) { Text("Refresh") }
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (entries.isEmpty() && !isLoading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Nothing here yet.", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                    Text("Share a message or link to Locco, or capture a thought. Your saved items will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(entries, key = { it.evidence.id }) { entry ->
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                entry.source.title ?: entry.source.kind.replace('_', ' '),
                                color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "${entry.source.kind.replace('_', ' ')} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(entry.evidence.capturedAt))}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall
                            )
                            val excerpt = entry.evidence.excerpt
                            Text(
                                excerpt?.let { if (it.length > 520) it.take(520) + "…" else it }
                                    ?: entry.evidence.contentHash.orEmpty(),
                                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium
                            )
                            entry.source.locator?.let {
                                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                item {
                    if (hasMore) {
                        OutlinedButton(onClick = onLoadOlder, enabled = !isLoading, modifier = Modifier.fillMaxWidth()) {
                            Text(if (isLoading) "Loading…" else "Load older evidence")
                        }
                    } else if (entries.isNotEmpty()) {
                        Text("You’re up to date.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.fillMaxWidth().padding(12.dp))
                    }
                }
            }
        }
    }
}


@Composable
private fun SessionLibraryScreen(
    sessions: List<Session>,
    error: String?,
    onOpen: (Session) -> Unit,
    onNew: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Saved", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall)
                Text("${sessions.size} saved groups", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onNew) { Text("New group") }
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (sessions.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No sessions yet.", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                    Text("Create a session and start adding notes.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 12.dp)) {
                items(sessions, key = { it.id }) { session ->
                    Card(Modifier.fillMaxWidth().clickable { onOpen(session) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(session.title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                            Text("${session.notes.size} notes · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(session.time))}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            session.notes.takeLast(2).forEach { note ->
                                Text(note.text, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Open", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
