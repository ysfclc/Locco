package com.locco.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ContextCompilerScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    compilation: ContextCompilation?,
    isLoading: Boolean,
    error: String?,
    onBuild: (String) -> Unit,
    onOpenEvidence: (String) -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = LoccoSpace.x4, vertical = LoccoSpace.x3),
        verticalArrangement = Arrangement.spacedBy(LoccoSpace.x3)
    ) {
        Text("Prepare context", style = MaterialTheme.typography.headlineLarge)
        Text(
            "Find relevant material in your encrypted library and assemble a bounded, source-linked context pack.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = !isLoading,
            label = { Text("What are you working on?") },
            placeholder = { Text("A topic, question, person, project…") },
            minLines = 2,
            maxLines = 4
        )
        Button(
            onClick = { onBuild(query) },
            enabled = query.isNotBlank() && !isLoading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isLoading) "Preparing…" else "Build context")
        }
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        compilation?.let { result ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(LoccoSpace.x3), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x1)) {
                    Text("Context ready", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${result.chunks.size} evidence items · ${result.estimatedEvidenceTokens}/${result.evidenceTokenBudget} estimated evidence tokens",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "${result.scannedEvidenceCount} recent records scanned · ${result.matchedEvidenceCount} matched · ${result.omittedEvidenceCount} omitted by budget",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (result.chunks.isEmpty()) {
                Text(
                    "No stored excerpts matched this query. Try different words or capture the source material first.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text("Included evidence", style = MaterialTheme.typography.titleLarge)
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(LoccoSpace.x2),
                    contentPadding = PaddingValues(bottom = LoccoSpace.x4)
                ) {
                    items(result.chunks, key = { it.evidenceId }) { chunk ->
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(LoccoSpace.x3), verticalArrangement = Arrangement.spacedBy(LoccoSpace.x2)) {
                                Text(chunk.sourceTitle, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${chunk.sourceKind.replace('_', ' ')} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(chunk.capturedAt))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(chunk.excerpt, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Matched: ${chunk.matchedTerms.joinToString(", ")} · score ${chunk.relevanceScore} · ~${chunk.estimatedTokens} tokens",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                chunk.sourceLocator?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                TextButton(onClick = { onOpenEvidence(chunk.evidenceId) }) {
                                    Text("Inspect original evidence")
                                }
                            }
                        }
                    }
                }
            }
            Text(
                "Deterministic retrieval only. No AI model has been called and no answer has been generated. Every included excerpt links to its original evidence.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } ?: if (!isLoading && error == null) {
            Text(
                "Locco will rank matching evidence, remove duplicates, and respect a fixed evidence budget. Nothing is sent to a server.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Spacer(Modifier.height(0.dp))
        }
    }
}
