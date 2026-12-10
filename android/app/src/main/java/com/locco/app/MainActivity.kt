package com.locco.app

import android.content.Intent
import android.os.Bundle
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.text.DateFormat
import java.util.Date
import java.util.UUID

// Kept for the legacy session kernel and encrypted-store compatibility tests.
internal data class Note(val id: String, val text: String, val time: Long)
internal data class Session(val id: String, val title: String, val time: Long, val notes: List<Note>)

internal data class SharedCapture(
    val token: String,
    val text: String,
    val title: String?,
    val error: String? = null,
    val document: SharedDocumentContent? = null
)
private enum class LoccoTab { Home, Library, Activity }
private enum class LoccoSecondaryRoute { Capture, Review, Settings, EvidenceDetail, Context }

class MainActivity : ComponentActivity() {
    private var incomingCapture by mutableStateOf<SharedCapture?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incomingCapture = parseSharedIntent(intent)
        setContent { LoccoAppRoot(incomingCapture) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingCapture = parseSharedIntent(intent)
    }

    private fun parseSharedIntent(intent: Intent?): SharedCapture? {
        if (intent == null) return null
        val token = UUID.randomUUID().toString()
        val sharedUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (intent.action == Intent.ACTION_SEND && sharedUri != null) {
            return SharedDocumentReader.read(contentResolver, sharedUri, intent.type, token)
        }
        return SharedCaptureParser.parse(
            action = intent.action,
            mimeType = intent.type,
            sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
            subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT),
            fallbackTitle = intent.getCharSequenceExtra(Intent.EXTRA_TITLE),
            token = token
        )
    }
}

@Composable
private fun LoccoAppRoot(sharedCapture: SharedCapture?) {
    val context = LocalContext.current
    var themeMode by remember(context) { mutableStateOf(LoccoPreferences.readThemeMode(context)) }
    val darkTheme = when (themeMode) {
        LoccoThemeMode.SYSTEM -> isSystemInDarkTheme()
        LoccoThemeMode.LIGHT -> false
        LoccoThemeMode.DARK -> true
    }
    LoccoTheme(darkTheme = darkTheme) {
        LoccoCore(
            sharedCapture = sharedCapture,
            themeMode = themeMode,
            onThemeModeChange = { mode ->
                themeMode = mode
                LoccoPreferences.writeThemeMode(context, mode)
            }
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun LoccoCore(
    sharedCapture: SharedCapture?,
    themeMode: LoccoThemeMode,
    onThemeModeChange: (LoccoThemeMode) -> Unit
) {
    val context = LocalContext.current
    val databaseResult = remember(context) { runCatching { LoccoDatabase.create(context.applicationContext) } }
    val database = databaseResult.getOrNull()
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(LoccoTab.Home) }
    var secondaryRoute by remember { mutableStateOf<LoccoSecondaryRoute?>(null) }
    var librarySection by remember { mutableStateOf(LibrarySection.EVIDENCE) }
    val libraryEvidenceListState = rememberLazyListState()
    var librarySearchQuery by remember { mutableStateOf("") }
    var selectedEvidenceId by remember { mutableStateOf<String?>(null) }
    var evidenceDetail by remember { mutableStateOf<TimelineEntry?>(null) }
    var evidenceHistory by remember { mutableStateOf<List<StoredCaptureClassification>>(emptyList()) }
    var isEvidenceDetailLoading by remember { mutableStateOf(false) }
    var evidenceDetailError by remember { mutableStateOf<String?>(null) }
    var captureText by remember { mutableStateOf("") }
    var captureTitle by remember { mutableStateOf("") }
    var captureSender by remember { mutableStateOf("") }
    var captureDocument by remember { mutableStateOf<SharedDocumentContent?>(null) }
    var captureLocator by remember { mutableStateOf("") }
    var captureKind by remember { mutableStateOf("manual_text") }
    var captureIntent by remember { mutableStateOf(CaptureIntent.NOTE) }
    var captureError by remember { mutableStateOf<String?>(null) }
    var captureNotice by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    var timeline by remember { mutableStateOf<List<TimelineEntry>>(emptyList()) }
    var classificationsByEvidenceId by remember { mutableStateOf<Map<String, StoredCaptureClassification>>(emptyMap()) }
    var nextCursor by remember { mutableStateOf<TimelineCursor?>(null) }
    var sessions by remember { mutableStateOf<List<Session>>(emptyList()) }
    var activeSessionId by remember { mutableStateOf<String?>(null) }
    var sessionError by remember { mutableStateOf<String?>(null) }
    val activeSession = sessions.firstOrNull { it.id == activeSessionId }
    var isTimelineLoading by remember { mutableStateOf(false) }
    var timelineLoadGeneration by remember { mutableStateOf(0) }
    var timelineError by remember { mutableStateOf<String?>(null) }
    var storageError by remember { mutableStateOf(databaseResult.exceptionOrNull()?.message) }
    var reviewItems by remember { mutableStateOf<List<CaptureReviewItem>>(emptyList()) }
    var isReviewLoading by remember { mutableStateOf(false) }
    var reviewRefreshGeneration by remember { mutableStateOf(0) }
    var reviewError by remember { mutableStateOf<String?>(null) }
    var contextQuery by remember { mutableStateOf("") }
    var contextCompilation by remember { mutableStateOf<ContextCompilation?>(null) }
    var isContextLoading by remember { mutableStateOf(false) }
    var contextError by remember { mutableStateOf<String?>(null) }

    fun openEvidence(evidenceId: String) {
        selectedEvidenceId = evidenceId
        evidenceDetail = null
        evidenceHistory = emptyList()
        evidenceDetailError = null
        secondaryRoute = LoccoSecondaryRoute.EvidenceDetail
    }

    DisposableEffect(database) {
        onDispose { runCatching { database?.close() } }
    }

    LaunchedEffect(sharedCapture?.token) {
        sharedCapture?.let { incoming ->
            selectedTab = LoccoTab.Home
            secondaryRoute = LoccoSecondaryRoute.Capture
            captureError = incoming.error
            captureNotice = if (incoming.error == null) {
                if (incoming.document != null) "Text document received. Review the extracted text and file fingerprint before saving."
                else "Shared text received. Review it before saving."
            } else null
            if (incoming.error == null) {
                captureText = incoming.text
                captureTitle = incoming.title.orEmpty()
                captureSender = ""
                captureDocument = incoming.document
                captureLocator = ""
                captureKind = if (incoming.document != null) "android_share_document" else "shared_text"
                captureIntent = if (incoming.document != null) CaptureIntent.DOCUMENT else CaptureIntent.UNCLASSIFIED
            } else {
                captureText = ""
                captureDocument = null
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
                selectedTab = LoccoTab.Home
                secondaryRoute = LoccoSecondaryRoute.Capture
                captureNotice = "Session created. Add your first note below."
            }.onFailure { failure ->
                sessionError = failure.message ?: "Locco could not create this session."
            }
            isSaving = false
        }
    }
    fun reloadTimeline(query: String? = null) {
        val db = database ?: return
        val generation = timelineLoadGeneration + 1
        timelineLoadGeneration = generation
        scope.launch {
            isTimelineLoading = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val page = db.readTimelinePage(limit = 40, query = query)
                    val classifications = db.readCaptureClassificationsForEvidence(page.entries.map { it.evidence.id })
                    page to classifications
                }
            }
            if (generation == timelineLoadGeneration) {
                result.onSuccess { (page, classifications) ->
                    timeline = page.entries
                    classificationsByEvidenceId = classifications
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
    }

    fun reloadReviewQueue() {
        val db = database ?: return
        val generation = reviewRefreshGeneration + 1
        reviewRefreshGeneration = generation
        scope.launch {
            isReviewLoading = true
            val result = withContext(Dispatchers.IO) {
                runCatching { db.readCaptureReviewItems(limit = 101) }
            }
            if (generation == reviewRefreshGeneration) {
                result.onSuccess {
                    reviewItems = it
                    reviewError = null
                }.onFailure { failure ->
                    reviewError = failure.message ?: "Locco could not load items awaiting review."
                }
                isReviewLoading = false
            }
        }
    }

    fun buildContext(query: String) {
        val db = database
        val normalizedQuery = query.trim()
        if (db == null) {
            contextError = storageError ?: "Encrypted storage is unavailable."
            return
        }
        if (normalizedQuery.isEmpty()) {
            contextError = "Enter a question or topic to prepare context."
            return
        }
        contextQuery = normalizedQuery
        contextCompilation = null
        contextError = null
        isContextLoading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val corpus = db.readTimelinePage(limit = 500).entries
                    ContextCompiler.compile(normalizedQuery, corpus)
                }
            }
            result.onSuccess { contextCompilation = it }
                .onFailure { failure ->
                    contextError = failure.message ?: "Locco could not prepare context from the encrypted library."
                }
            isContextLoading = false
        }
    }

    fun loadOlder() {
        val db = database ?: return
        val cursor = nextCursor ?: return
        if (isTimelineLoading) return
        val generation = timelineLoadGeneration + 1
        timelineLoadGeneration = generation
        scope.launch {
            isTimelineLoading = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val query = librarySearchQuery.takeIf { selectedTab == LoccoTab.Library && librarySection == LibrarySection.EVIDENCE }
                    val page = db.readTimelinePage(40, cursor, query)
                    val classifications = db.readCaptureClassificationsForEvidence(page.entries.map { it.evidence.id })
                    page to classifications
                }
            }
            if (generation == timelineLoadGeneration) {
                result.onSuccess { (page, classifications) ->
                    timeline = timeline + page.entries
                    classificationsByEvidenceId = classificationsByEvidenceId + classifications
                    nextCursor = page.nextCursor
                    timelineError = null
                }.onFailure { failure ->
                    timelineError = failure.message ?: "Locco could not load the next timeline page."
                }
                isTimelineLoading = false
            }
        }
    }

    fun resolveReviewItem(item: CaptureReviewItem, intent: CaptureIntent) {
        val db = database ?: return
        if (isSaving) return
        val evidenceText = item.evidence.excerpt.orEmpty()
        val draft = runCatching {
            CaptureClassificationFactory.create(
                intent = intent,
                evidenceId = item.evidence.id,
                evidenceText = evidenceText,
                sourceUrl = item.source.locator,
                title = item.source.title
            )
        }.getOrElse { failure ->
            reviewError = failure.message ?: "This item cannot be confirmed with that type."
            return
        }

        isSaving = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { db.storeCaptureClassification(draft, System.currentTimeMillis(), expectedRevision = item.classification.revision) }
            }
            result.onSuccess {
                reviewError = null
                captureNotice = when (intent) {
                    CaptureIntent.NOTE -> "Confirmed as a note."
                    CaptureIntent.LINK -> "Confirmed as a link."
                    CaptureIntent.MESSAGE -> "Confirmed as a message."
                    CaptureIntent.DOCUMENT -> "Document classification requires its original file metadata."
                    CaptureIntent.UNCLASSIFIED -> "Item remains unclassified."
                }
                reloadTimeline()
                reloadReviewQueue()
            }.onFailure { failure ->
                reviewError = failure.message ?: "Locco could not save this review decision."
            }
            isSaving = false
        }
    }

    fun saveCapture() {
        val db = database
        if (db == null || storageError != null || isSaving) return
        val selectedIntent = captureIntent
        val textValue = captureText
        val titleValue = captureTitle
        val senderValue = captureSender
        val documentValue = captureDocument
        val locatorValue = captureLocator
        val sourceKindValue = captureKind
        if (textValue.isBlank()) {
            captureError = if (selectedIntent == CaptureIntent.LINK) {
                "Add the page URL or some page content before saving."
            } else {
                "Add some content before saving."
            }
            return
        }

        val capturedAt = System.currentTimeMillis()
        val prepared = runCatching {
            CaptureKernel.prepare(
                text = textValue,
                title = titleValue,
                locator = locatorValue,
                capturedAt = capturedAt,
                sourceId = UUID.randomUUID().toString(),
                evidenceId = UUID.randomUUID().toString(),
                sourceKind = sourceKindValue,
                contentHashOverride = documentValue?.contentHash
            )
        }.getOrElse { failure ->
            captureError = failure.message ?: "This content could not be captured."
            return
        } ?: run {
            captureError = "Add some content before saving."
            return
        }

        val evidenceText = requireNotNull(prepared.evidence.excerpt) {
            "The capture has no readable text to classify."
        }
        val classification = runCatching {
            CaptureClassificationFactory.create(
                intent = selectedIntent,
                evidenceId = prepared.evidence.id,
                evidenceText = evidenceText,
                sourceUrl = prepared.source.locator,
                title = titleValue.takeIf(String::isNotBlank)?.let { prepared.source.title },
                sender = senderValue,
                documentFileName = documentValue?.fileName,
                documentMimeType = documentValue?.mimeType,
                documentContentHash = documentValue?.contentHash
            )
        }.getOrElse { failure ->
            captureError = failure.message ?: "This content could not be classified safely."
            return
        }

        val nextSession = if (selectedIntent == CaptureIntent.NOTE) {
            SessionKernel.capture(
                current = activeSession,
                text = evidenceText,
                timestamp = capturedAt,
                noteId = UUID.randomUUID().toString(),
                sessionId = UUID.randomUUID().toString()
            )
        } else null
        if (selectedIntent == CaptureIntent.NOTE && nextSession == null) {
            captureError = "Add some content before saving."
            return
        }

        isSaving = true
        scope.launch {
            captureError = null
            sessionError = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (selectedIntent == CaptureIntent.NOTE) {
                        val session = requireNotNull(nextSession)
                        val note = session.notes.last()
                        db.storeSessionNoteWithEvidence(
                            session,
                            note,
                            prepared.source,
                            prepared.evidence,
                            classification
                        )
                    } else {
                        db.storeTypedCaptureWithEvidence(
                            prepared.source,
                            prepared.evidence,
                            classification
                        )
                    }
                    nextSession
                }
            }
            result.onSuccess { savedSession ->
                if (savedSession != null) {
                    sessions = (sessions.filterNot { it.id == savedSession.id } + savedSession)
                        .sortedWith(compareByDescending<Session> { it.time }.thenBy { it.id })
                    activeSessionId = savedSession.id
                    captureNotice = "Saved as a note in session \"${savedSession.title}\"."
                } else {
                    captureNotice = when (selectedIntent) {
                        CaptureIntent.LINK -> "Saved as a link. Its source evidence is preserved."
                        CaptureIntent.MESSAGE -> "Saved as a message. Its original evidence is preserved."
                        CaptureIntent.DOCUMENT -> "Saved document text, source evidence and the original file fingerprint."
                        CaptureIntent.UNCLASSIFIED -> "Saved to Review without assigning a semantic type."
                        CaptureIntent.NOTE -> "Saved."
                    }
                }
                captureText = ""
                captureTitle = ""
                captureSender = ""
                captureDocument = null
                captureLocator = ""
                captureKind = "manual_text"
                captureIntent = CaptureIntent.NOTE
                selectedTab = LoccoTab.Home
                secondaryRoute = if (selectedIntent == CaptureIntent.UNCLASSIFIED) LoccoSecondaryRoute.Review else null
                reloadReviewQueue()

                reloadTimeline()
            }.onFailure { failure ->
                captureError = failure.message ?: "Locco could not save this capture and its evidence."
            }
            isSaving = false
        }
    }
    LaunchedEffect(database) {
        reloadTimeline()
        reloadReviewQueue()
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

    LaunchedEffect(selectedTab, librarySection, librarySearchQuery, secondaryRoute, database) {
        if (selectedTab == LoccoTab.Library && librarySection == LibrarySection.EVIDENCE && secondaryRoute == null) {
            delay(220)
            reloadTimeline(librarySearchQuery)
        }
    }

    LaunchedEffect(selectedEvidenceId, secondaryRoute, database) {
        if (secondaryRoute != LoccoSecondaryRoute.EvidenceDetail) return@LaunchedEffect
        val evidenceId = selectedEvidenceId ?: return@LaunchedEffect
        val db = database
        if (db == null) {
            evidenceDetailError = storageError ?: "Encrypted storage is unavailable."
            isEvidenceDetailLoading = false
            return@LaunchedEffect
        }
        isEvidenceDetailLoading = true
        evidenceDetailError = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                db.readEvidenceById(evidenceId) to db.readCaptureClassificationHistory(evidenceId, limit = 100)
            }
        }
        result.onSuccess { (entry, history) ->
            evidenceDetail = entry
            evidenceHistory = history
            evidenceDetailError = null
        }.onFailure { failure ->
            evidenceDetail = null
            evidenceHistory = emptyList()
            evidenceDetailError = failure.message ?: "Locco could not read this evidence record."
        }
        isEvidenceDetailLoading = false
    }

    BackHandler(enabled = secondaryRoute != null) {
        secondaryRoute = null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (secondaryRoute) {
                            LoccoSecondaryRoute.Capture -> "Capture"
                            LoccoSecondaryRoute.Review -> "Review"
                            LoccoSecondaryRoute.Settings -> "Settings"
                            LoccoSecondaryRoute.EvidenceDetail -> "Evidence"
                            LoccoSecondaryRoute.Context -> "Prepare context"
                            null -> when (selectedTab) {
                                LoccoTab.Home -> "Locco"
                                LoccoTab.Library -> "Library"
                                LoccoTab.Activity -> "Activity"
                            }
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    if (secondaryRoute != null) {
                        IconButton(onClick = { secondaryRoute = null }) {
                            Icon(painterResource(R.drawable.ic_back), contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (secondaryRoute == null) {
                        IconButton(onClick = { secondaryRoute = LoccoSecondaryRoute.Settings }) {
                            Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            if (secondaryRoute == null) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    listOf(
                        Triple(LoccoTab.Home, "Home", R.drawable.ic_home),
                        Triple(LoccoTab.Library, "Library", R.drawable.ic_library),
                        Triple(LoccoTab.Activity, "Activity", R.drawable.ic_activity)
                    ).forEach { (tab, label, icon) ->
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = {
                                selectedTab = tab
                                if (tab != LoccoTab.Library) reloadTimeline()
                            },
                            icon = { Icon(painterResource(icon), contentDescription = null) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (secondaryRoute == null && selectedTab != LoccoTab.Home) {
                FloatingActionButton(onClick = { secondaryRoute = LoccoSecondaryRoute.Capture }) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = "Capture")
                }
            }
        }
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when (secondaryRoute) {
                LoccoSecondaryRoute.Capture -> CaptureScreen(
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
                    sender = captureSender,
                    onSenderChange = { captureSender = it; captureError = null },
                    document = captureDocument,
                    locator = captureLocator,
                    onLocatorChange = { captureLocator = it; captureError = null },
                    sourceKind = captureKind,
                    intent = captureIntent,
                    onIntentChange = { captureIntent = it; captureError = null },
                    notice = captureNotice,
                    error = captureError ?: storageError,
                    sessionError = sessionError,
                    isSaving = isSaving,
                    onSave = ::saveCapture,
                    onNewSession = ::createSession,
                    onOpenSessions = {
                        secondaryRoute = null
                        selectedTab = LoccoTab.Library
                        librarySection = LibrarySection.SESSIONS
                    },
                    onViewTimeline = {
                        secondaryRoute = null
                        selectedTab = LoccoTab.Library
                        librarySection = LibrarySection.EVIDENCE
                    }
                )
                LoccoSecondaryRoute.Review -> ReviewScreen(
                    items = reviewItems,
                    isLoading = isReviewLoading,
                    isSaving = isSaving,
                    error = reviewError ?: storageError,
                    onRefresh = ::reloadReviewQueue,
                    onSaveAsNote = { resolveReviewItem(it, CaptureIntent.NOTE) },
                    onSaveAsLink = { resolveReviewItem(it, CaptureIntent.LINK) },
                    onSaveAsMessage = { resolveReviewItem(it, CaptureIntent.MESSAGE) }
                )
                LoccoSecondaryRoute.Context -> ContextCompilerScreen(
                    query = contextQuery,
                    onQueryChange = { contextQuery = it.take(512) },
                    compilation = contextCompilation,
                    isLoading = isContextLoading,
                    error = contextError,
                    onBuild = ::buildContext,
                    onOpenEvidence = ::openEvidence
                )
                LoccoSecondaryRoute.EvidenceDetail -> EvidenceDetailScreen(
                    entry = evidenceDetail,
                    classifications = evidenceHistory,
                    isLoading = isEvidenceDetailLoading,
                    error = evidenceDetailError
                )
                LoccoSecondaryRoute.Settings -> SettingsScreen(
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    databaseReady = database != null,
                    storageError = storageError,
                    onManageActivity = {
                        secondaryRoute = null
                        selectedTab = LoccoTab.Activity
                    },
                    onOpenAndroidSettings = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        )
                    }
                )
                null -> when (selectedTab) {
                    LoccoTab.Home -> HomeScreen(
                        recentEntries = timeline.take(3),
                        classificationsByEvidenceId = classificationsByEvidenceId,
                        reviewCount = reviewItems.size,
                        isLoading = isTimelineLoading,
                        error = timelineError ?: storageError,
                        onCapture = { secondaryRoute = LoccoSecondaryRoute.Capture },
                        onOpenReview = { secondaryRoute = LoccoSecondaryRoute.Review },
                        onPrepareContext = { secondaryRoute = LoccoSecondaryRoute.Context },
                        onOpenLibrary = {
                            selectedTab = LoccoTab.Library
                            librarySection = LibrarySection.EVIDENCE
                        },
                        onOpenEvidence = ::openEvidence
                    )
                    LoccoTab.Library -> LibraryScreen(
                        section = librarySection,
                        onSectionChange = { librarySection = it },
                        entries = timeline,
                        classificationsByEvidenceId = classificationsByEvidenceId,
                        sessions = sessions,
                        isLoading = isTimelineLoading,
                        error = timelineError ?: storageError,
                        sessionError = sessionError,
                        hasMore = nextCursor != null,
                        searchQuery = librarySearchQuery,
                        listState = libraryEvidenceListState,
                        onSearchQueryChange = { value ->
                            val next = value.take(256)
                            if (next != librarySearchQuery) {
                                librarySearchQuery = next
                                timelineLoadGeneration += 1
                                scope.launch { libraryEvidenceListState.scrollToItem(0) }
                                timeline = emptyList()
                                classificationsByEvidenceId = emptyMap()
                                nextCursor = null
                                isTimelineLoading = database != null
                                timelineError = null
                            }
                        },
                        onRefresh = { reloadTimeline(librarySearchQuery) },
                        onLoadOlder = ::loadOlder,
                        onOpenEvidence = ::openEvidence,
                        onOpenSession = { session ->
                            activeSessionId = session.id
                            secondaryRoute = LoccoSecondaryRoute.Capture
                        },
                        onNewSession = ::createSession
                    )
                    LoccoTab.Activity -> ObserverScreen()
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
    sender: String,
    onSenderChange: (String) -> Unit,
    document: SharedDocumentContent?,
    locator: String,
    onLocatorChange: (String) -> Unit,
    sourceKind: String,
    intent: CaptureIntent,
    onIntentChange: (CaptureIntent) -> Unit,
    notice: String?,
    error: String?,
    sessionError: String?,
    isSaving: Boolean,
    onSave: () -> Unit,
    onNewSession: () -> Unit,
    onOpenSessions: () -> Unit,
    onViewTimeline: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Keep what matters.", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineLarge)
        if (intent == CaptureIntent.NOTE) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(activeSession?.title ?: "New session on save", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text("${activeSession?.notes?.size ?: 0} notes in this session", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = onOpenSessions) { Text("Switch") }
                TextButton(onClick = onNewSession, enabled = !isSaving) { Text("New") }
            }
            if (activeSession == null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Text("Save your first note to create a session, or start an empty session with New.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall)
                }
            } else if (activeSession.notes.isNotEmpty()) {
                Text("Session notes", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                activeSession.notes.forEach { note ->
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(note.text, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.time)),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Text("Choose how Locco should keep this content.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = intent == CaptureIntent.NOTE,
                onClick = { onIntentChange(CaptureIntent.NOTE) },
                enabled = !isSaving,
                label = { Text("Note") }
            )
            if (document == null) {
                FilterChip(
                    selected = intent == CaptureIntent.LINK,
                    onClick = { onIntentChange(CaptureIntent.LINK) },
                    enabled = !isSaving,
                    label = { Text("Link") }
                )
            }
            FilterChip(
                selected = intent == CaptureIntent.MESSAGE,
                onClick = { onIntentChange(CaptureIntent.MESSAGE) },
                enabled = !isSaving,
                label = { Text("Message") }
            )
            if (document != null) {
                FilterChip(
                    selected = intent == CaptureIntent.DOCUMENT,
                    onClick = { onIntentChange(CaptureIntent.DOCUMENT) },
                    enabled = !isSaving,
                    label = { Text("Document") }
                )
            }
            if (document == null) {
                FilterChip(
                    selected = intent == CaptureIntent.UNCLASSIFIED,
                    onClick = { onIntentChange(CaptureIntent.UNCLASSIFIED) },
                    enabled = !isSaving,
                    label = { Text("Review later") }
                )
            }
        }
        if (intent == CaptureIntent.DOCUMENT && document != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(document.fileName, color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.SemiBold)
                    Text(document.mimeType, color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelSmall)
                    Text("SHA-256  ${document.contentHash}", color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelSmall)
                    Text(
                        "Locco stores extracted text and its fingerprint in encrypted storage. The original binary attachment is not retained in this version.",
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        if (intent == CaptureIntent.UNCLASSIFIED) {
            Text(
                "Locco will preserve the original evidence without guessing what it means.",
                color = MaterialTheme.colorScheme.secondary,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (sourceKind == "shared_text" && notice != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text(notice, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        } else if (notice != null) {
            Text(notice, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
        }
        if (intent == CaptureIntent.MESSAGE) {
            OutlinedTextField(
                value = sender,
                onValueChange = onSenderChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !isSaving,
                label = { Text("Sender (optional)") },
                placeholder = { Text("Who sent this message?") }
            )
        }
        OutlinedTextField(
            value = text, onValueChange = onTextChange, modifier = Modifier.fillMaxWidth(), enabled = !isSaving,
            label = { Text(when (intent) {
                CaptureIntent.LINK -> "Page URL or content"
                CaptureIntent.MESSAGE -> "Message content"
                CaptureIntent.DOCUMENT -> "Extracted document text"
                else -> "Content"
            }) },
            placeholder = { Text(when (intent) {
                CaptureIntent.LINK -> "Paste a page URL or its content…"
                CaptureIntent.MESSAGE -> "Paste the message or conversation excerpt…"
                CaptureIntent.DOCUMENT -> "Read-only text extracted from the shared file"
                else -> "Write or review something worth keeping…"
            }) },
            readOnly = document != null,
            minLines = 5, maxLines = 12
        )
        OutlinedTextField(
            value = title, onValueChange = onTitleChange, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !isSaving,
            label = { Text("Source title (optional)") }, placeholder = { Text("A short name for this source") }
        )
        if (document == null) {
            OutlinedTextField(
                value = locator, onValueChange = onLocatorChange, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !isSaving,
                label = { Text(if (intent == CaptureIntent.LINK) "Link URL (required if not in content)" else "Source URL (optional)") },
                placeholder = { Text("https://…") }
            )
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (sessionError != null) Text(sessionError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onViewTimeline) { Text("Evidence") }
            Spacer(Modifier.weight(1f))
            Button(onClick = onSave, enabled = text.isNotBlank() && !isSaving && error == null) {
                Text(
                    if (isSaving) "Saving…" else when (intent) {
                        CaptureIntent.NOTE -> "Save note"
                        CaptureIntent.LINK -> "Save link"
                        CaptureIntent.MESSAGE -> "Save message"
                        CaptureIntent.DOCUMENT -> "Save document"
                        CaptureIntent.UNCLASSIFIED -> "Send to review"
                    }
                )
            }
        }
        Text(
            if (document != null) "Extracted text and evidence are encrypted locally; original file bytes are not retained."
            else "Original content and source evidence are stored locally in encrypted storage.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}
@Composable
private fun ReviewScreen(
    items: List<CaptureReviewItem>,
    isLoading: Boolean,
    isSaving: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onSaveAsNote: (CaptureReviewItem) -> Unit,
    onSaveAsLink: (CaptureReviewItem) -> Unit,
    onSaveAsMessage: (CaptureReviewItem) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Needs your judgement", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (items.isEmpty()) "No pending interpretations" else "${items.size} items awaiting review",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            TextButton(onClick = onRefresh, enabled = !isLoading) { Text("Refresh") }
        }
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (items.isEmpty() && isLoading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (items.isEmpty() && error != null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("The review queue is unavailable. Refresh to try again.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("You're all caught up.", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Shared content without a clear type will wait here until you decide what it is.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(items, key = { it.classification.id }) { item ->
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                item.source.title ?: item.source.kind.replace('_', ' '),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                item.classification.targetKind?.replace('_', ' ') ?: "Unclassified",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                "${item.source.kind.replace('_', ' ')} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.evidence.capturedAt))}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                item.evidence.excerpt ?: "Content text is unavailable; only its evidence reference is retained.",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            item.source.locator?.let { locator ->
                                Text(locator, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                            }
                            item.classification.reason?.let {
                                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onSaveAsNote(item) },
                                    enabled = !isSaving && !item.evidence.excerpt.isNullOrBlank()
                                ) { Text("Confirm as note") }
                                if (!item.source.locator.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = { onSaveAsLink(item) },
                                        enabled = !isSaving
                                    ) { Text("Confirm as link") }
                                }
                            }
                            TextButton(
                                onClick = { onSaveAsMessage(item) },
                                enabled = !isSaving && !item.evidence.excerpt.isNullOrBlank()
                            ) { Text("Confirm as message") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TimelineScreen(
    entries: List<TimelineEntry>,
    classificationsByEvidenceId: Map<String, StoredCaptureClassification>,
    isLoading: Boolean,
    error: String?,
    hasMore: Boolean,
    searchQuery: String,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onSearchQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadOlder: () -> Unit,
    onOpenEvidence: (String) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Your evidence", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (searchQuery.isBlank()) "${entries.size} items loaded" else "${entries.size} matches loaded",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            TextButton(onClick = onRefresh, enabled = !isLoading) { Text("Refresh") }
        }
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search all evidence") }
        )
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (entries.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (isLoading) {
                    CircularProgressIndicator()
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when {
                                error != null -> "Could not load evidence."
                                searchQuery.isBlank() -> "Nothing captured yet."
                                else -> "No evidence matches this search."
                            },
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            when {
                                error != null -> "Your stored evidence was not changed. Try refreshing."
                                searchQuery.isBlank() -> "Save text from Capture or share it here from another app."
                                else -> "Try another phrase or clear the search."
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(entries, key = { it.evidence.id }) { entry ->
                    Card(
                        Modifier.fillMaxWidth().clickable { onOpenEvidence(entry.evidence.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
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
                            val classification = classificationsByEvidenceId[entry.evidence.id]
                            val semanticStatus = when {
                                classification == null -> "No semantic label"
                                classification.reviewState == CaptureReviewState.NEEDS_REVIEW ->
                                    classification.targetKind?.let { "Review: ${it.replace('_', ' ')}" } ?: "Needs review"
                                classification.reviewState == CaptureReviewState.REJECTED ->
                                    classification.targetKind?.let { "Rejected: ${it.replace('_', ' ')}" } ?: "Rejected"
                                else -> classification.targetKind?.replace('_', ' ') ?: "Unclassified"
                            }
                            Text(semanticStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            val excerpt = entry.evidence.excerpt
                            Text(
                                excerpt?.let { if (it.length > 520) it.take(520) + "…" else it }
                                    ?: entry.evidence.contentHash.orEmpty(),
                                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium
                            )
                            entry.source.locator?.let {
                                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                            }
                            Text("Inspect evidence", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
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
internal fun SessionLibraryScreen(
    sessions: List<Session>,
    error: String?,
    onOpen: (Session) -> Unit,
    onNew: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sessions", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall)
                Text("${sessions.size} saved sessions", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onNew) { Text("New session") }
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
                            Text("Open session", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
