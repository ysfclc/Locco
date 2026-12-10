package com.locco.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
internal fun HomeScreen(
    recentEntries: List<TimelineEntry>,
    classificationsByEvidenceId: Map<String, StoredCaptureClassification>,
    reviewCount: Int,
    isLoading: Boolean,
    error: String?,
    onCapture: () -> Unit,
    onOpenReview: () -> Unit,
    onPrepareContext: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenEvidence: (String) -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = LoccoSpace.x4, vertical = LoccoSpace.x3),
        verticalArrangement = Arrangement.spacedBy(LoccoSpace.x4)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(LoccoSpace.x1)) {
            Text("Your workspace", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(
                "Keep what matters. Understand where it came from.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Button(
            onClick = onCapture,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            contentPadding = PaddingValues(horizontal = LoccoSpace.x4, vertical = LoccoSpace.x3)
        ) {
            Icon(painterResourceCompat(R.drawable.ic_add), contentDescription = null)
            Spacer(Modifier.width(LoccoSpace.x2))
            Text("Capture something", style = MaterialTheme.typography.labelLarge)
        }

        OutlinedButton(
            onClick = onPrepareContext,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) {
            Text("Prepare context from your library")
        }

        val reviewSummary = homeReviewSummary(reviewCount)
        if (reviewSummary.isVisible) {
            Card(
                Modifier.fillMaxWidth().clickable(onClick = onOpenReview),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(LoccoSpace.x4),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LoccoSpace.x3)
                ) {
                    Icon(
                        painterResourceCompat(R.drawable.ic_review),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x1)) {
                        Text("Review", style = MaterialTheme.typography.titleMedium)
                        Text(
                            reviewSummary.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        reviewSummary.countLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Recently captured", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenLibrary) { Text("Library") }
        }

        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        when {
            recentEntries.isEmpty() && isLoading -> {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            recentEntries.isEmpty() -> {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(LoccoSpace.x5),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(LoccoSpace.x2)
                    ) {
                        Text("Your library starts here", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Capture a note, save a link, or share content from another app. Locco keeps the original source and evidence.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            else -> {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(LoccoSpace.x2),
                    contentPadding = PaddingValues(bottom = LoccoSpace.x4)
                ) {
                    items(recentEntries, key = { it.evidence.id }) { entry ->
                        HomeEvidenceCard(
                            entry = entry,
                            classification = classificationsByEvidenceId[entry.evidence.id],
                            onClick = { onOpenEvidence(entry.evidence.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeEvidenceCard(
    entry: TimelineEntry,
    classification: StoredCaptureClassification?,
    onClick: () -> Unit
) {
    val semanticStatus = when {
        classification == null -> "No semantic label"
        classification.reviewState == CaptureReviewState.NEEDS_REVIEW -> "Needs review"
        classification.reviewState == CaptureReviewState.REJECTED -> "Rejected"
        else -> classification.targetKind?.replace('_', ' ') ?: "Unclassified"
    }
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.fillMaxWidth().padding(LoccoSpace.x3), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x1)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.source.title ?: entry.source.kind.replace('_', ' '),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(semanticStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                entry.evidence.excerpt ?: "Evidence text is unavailable.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
            Text(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(entry.evidence.capturedAt)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal enum class LibrarySection { EVIDENCE, SESSIONS }

@Composable
internal fun LibraryScreen(
    section: LibrarySection,
    onSectionChange: (LibrarySection) -> Unit,
    entries: List<TimelineEntry>,
    classificationsByEvidenceId: Map<String, StoredCaptureClassification>,
    sessions: List<Session>,
    isLoading: Boolean,
    error: String?,
    sessionError: String?,
    hasMore: Boolean,
    searchQuery: String,
    listState: LazyListState,
    onSearchQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadOlder: () -> Unit,
    onOpenEvidence: (String) -> Unit,
    onOpenSession: (Session) -> Unit,
    onNewSession: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = if (section == LibrarySection.EVIDENCE) 0 else 1) {
            Tab(
                selected = section == LibrarySection.EVIDENCE,
                onClick = { onSectionChange(LibrarySection.EVIDENCE) },
                text = { Text("Evidence") }
            )
            Tab(
                selected = section == LibrarySection.SESSIONS,
                onClick = { onSectionChange(LibrarySection.SESSIONS) },
                text = { Text("Sessions") }
            )
        }
        when (section) {
            LibrarySection.EVIDENCE -> TimelineScreen(
                entries = entries,
                classificationsByEvidenceId = classificationsByEvidenceId,
                isLoading = isLoading,
                error = error,
                hasMore = hasMore,
                searchQuery = searchQuery,
                listState = listState,
                onSearchQueryChange = onSearchQueryChange,
                onRefresh = onRefresh,
                onLoadOlder = onLoadOlder,
                onOpenEvidence = onOpenEvidence
            )
            LibrarySection.SESSIONS -> SessionLibraryScreen(
                sessions = sessions,
                error = sessionError,
                onOpen = onOpenSession,
                onNew = onNewSession
            )
        }
    }
}

@Composable
internal fun SettingsScreen(
    themeMode: LoccoThemeMode,
    onThemeModeChange: (LoccoThemeMode) -> Unit,
    databaseReady: Boolean,
    storageError: String?,
    onManageActivity: () -> Unit,
    onOpenAndroidSettings: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = LoccoSpace.x4, vertical = LoccoSpace.x3),
        verticalArrangement = Arrangement.spacedBy(LoccoSpace.x4)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(LoccoSpace.x1)) {
            Text("Settings", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Control how Locco looks and how Android access is managed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(LoccoSpace.x4), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x2)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                LoccoThemeMode.entries.forEach { mode ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = LoccoSpace.x12).clickable { onThemeModeChange(mode) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = themeMode == mode, onClick = { onThemeModeChange(mode) })
                        Spacer(Modifier.width(LoccoSpace.x2))
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(LoccoSpace.x4), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x2)) {
                Text("Local storage", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (databaseReady) "Encrypted local database is available."
                    else "Encrypted local database is unavailable.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (databaseReady) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
                storageError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Text(
                    "Capture and observation records remain on this device. Encryption does not replace backup or export; those controls are not yet available.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(LoccoSpace.x4), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x2)) {
                Text("Privacy and permissions", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Manage selected apps, notification content and visible UI capture separately in Activity. Android permissions remain under your control.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onManageActivity, modifier = Modifier.fillMaxWidth()) {
                    Text("Manage observation sources")
                }
                TextButton(onClick = onOpenAndroidSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("Open Android app settings")
                }
            }
        }
    }
}

@Composable
private fun painterResourceCompat(id: Int) = androidx.compose.ui.res.painterResource(id)


@Composable
internal fun EvidenceDetailScreen(
    entry: TimelineEntry?,
    classifications: List<StoredCaptureClassification>,
    isLoading: Boolean,
    error: String?
) {
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = LoccoSpace.x4, vertical = LoccoSpace.x3),
        verticalArrangement = Arrangement.spacedBy(LoccoSpace.x3)
    ) {
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        when {
            isLoading && entry == null -> Box(Modifier.fillMaxWidth().padding(LoccoSpace.x8), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            entry == null -> Text(
                "This evidence record is no longer available in the encrypted library.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> {
                Text("Original evidence", style = MaterialTheme.typography.titleLarge)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(LoccoSpace.x4), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x3)) {
                        Text(
                            entry.evidence.excerpt ?: "Not available in the stored excerpt. A content hash may still be present.",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        EvidenceDetailField("Content hash", entry.evidence.contentHash ?: "Not available")
                    }
                }
                Text("Origin", style = MaterialTheme.typography.titleLarge)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(LoccoSpace.x4), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x3)) {
                        EvidenceDetailField("Source title", entry.source.title ?: "Not available")
                        EvidenceDetailField("Source kind", entry.source.kind)
                        EvidenceDetailField("Locator", entry.source.locator ?: "Not available")
                        EvidenceDetailField("Evidence captured", DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(entry.evidence.capturedAt)))
                        EvidenceDetailField("Source recorded", DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(entry.source.capturedAt)))
                        EvidenceDetailField("Evidence ID", entry.evidence.id)
                        EvidenceDetailField("Source ID", entry.source.id)
                    }
                }
                Text("Classification history", style = MaterialTheme.typography.titleLarge)
                if (classifications.isEmpty()) {
                    Text("No classification revision is stored for this evidence.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    classifications.forEach { revision ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.fillMaxWidth().padding(LoccoSpace.x4), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x2)) {
                                Text(
                                    "${revision.targetKind?.replace('_', ' ') ?: "Unclassified"} · ${revision.reviewState.wireValue.replace('_', ' ')}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                EvidenceDetailField("Revision", revision.revision.toString())
                                EvidenceDetailField("Method", revision.method ?: "Not recorded")
                                EvidenceDetailField("Recorded", DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(revision.createdAt)))
                                EvidenceDetailField("Reason", revision.reason ?: "Not recorded")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EvidenceDetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(LoccoSpace.x1)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
