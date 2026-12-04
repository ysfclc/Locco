package com.locco.app

import android.content.Context
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class LoccoDatabaseKeyInstrumentedTest {
    private lateinit var context: Context
    private lateinit var database: File

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        database = context.getDatabasePath("locco_kernel.db")
        clearState()
    }

    @After
    fun tearDown() {
        clearState()
    }

    @Test
    fun generatedDatabaseKeyCanBeUnwrappedAfterProcessLikeReopen() {
        val first = LoccoDatabaseKey.obtain(context)
        val second = LoccoDatabaseKey.obtain(context)
        try {
            assertArrayEquals(first, second)
            assertTrue(first.size == 32)
        } finally {
            first.fill(0)
            second.fill(0)
        }
    }

    @Test
    fun existingZeroByteDatabaseWithoutEnvelopeFailsClosed() {
        database.parentFile?.mkdirs()
        check(database.createNewFile())
        assertThrows(IllegalStateException::class.java) { LoccoDatabaseKey.obtain(context) }
        check(database.exists())
        assertTrue(database.length() == 0L)
    }

    @Test
    fun existingPlaintextDatabaseWithoutEnvelopeIsPreserved() {
        database.parentFile?.mkdirs()
        database.writeBytes("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(64))
        assertThrows(IllegalStateException::class.java) { LoccoDatabaseKey.obtain(context) }
        assertTrue(database.exists())
        assertTrue(database.readBytes().take(16).toByteArray()
            .contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun missingKeystoreWrappingKeyDoesNotReplaceExistingEncryptedDatabase() {
        val session = Session(
            "key-loss-session", "Preserve encrypted data", 10L,
            listOf(Note("key-loss-note", "Do not replace this content", 11L))
        )
        val db = LoccoDatabase.create(context)
        try {
            db.replaceSessions(listOf(session))
        } finally {
            db.close()
        }
        val originalDatabase = database.readBytes()

        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            .deleteEntry("com.locco.app.database.wrap.v1")

        assertThrows(IllegalStateException::class.java) { LoccoDatabase.create(context) }
        assertTrue(database.exists())
        assertArrayEquals("The encrypted database must remain byte-for-byte unchanged",
            originalDatabase, database.readBytes())
    }

    @Test
    fun malformedKeyEnvelopeFailsClosed() {
        context.getSharedPreferences("locco_database_key_v1", Context.MODE_PRIVATE)
            .edit().putString("wrapped_key", "!").commit()
        assertThrows(IllegalStateException::class.java) { LoccoDatabaseKey.obtain(context) }
        assertTrue(!database.exists())
    }

    @Test
    fun tamperedKeyEnvelopeDoesNotReplaceExistingEncryptedDatabase() {
        val session = Session(
            "tampered-envelope-session", "Preserve encrypted data", 20L,
            listOf(Note("tampered-envelope-note", "Do not reset this database", 21L))
        )
        val db = LoccoDatabase.create(context)
        try {
            db.replaceSessions(listOf(session))
        } finally {
            db.close()
        }
        val originalDatabase = database.readBytes()
        val prefs = context.getSharedPreferences("locco_database_key_v1", Context.MODE_PRIVATE)
        val encoded = checkNotNull(prefs.getString("wrapped_key", null))
        val envelope = Base64.decode(encoded, Base64.NO_WRAP)
        envelope[envelope.lastIndex] = (envelope.last().toInt() xor 0x01).toByte()
        assertTrue(prefs.edit()
            .putString("wrapped_key", Base64.encodeToString(envelope, Base64.NO_WRAP))
            .commit())
        envelope.fill(0)

        assertThrows(IllegalStateException::class.java) { LoccoDatabase.create(context) }
        assertTrue(database.exists())
        assertArrayEquals("A tampered key envelope must never reset the encrypted database",
            originalDatabase, database.readBytes())
    }

    @Test
    fun actualSessionContentIsEncryptedOnDiskAndReadableAfterReopen() {
        val sentinel = "LOCCO_ENCRYPTION_SENTINEL_7f39b2c1"
        val session = Session(
            "session-encryption-check", "Encryption verification", 1_800_000_000_000L,
            listOf(Note("note-encryption-check", sentinel, 1_800_000_000_001L))
        )
        val firstOpen = LoccoDatabase.create(context)
        firstOpen.replaceSessions(listOf(session))
        assertEquals(listOf(session), firstOpen.readSessions())
        firstOpen.close()

        assertTrue(database.exists())
        assertFalse(database.readBytes().take(16).toByteArray()
            .contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)))
        val artifacts = listOf(
            database, File(database.path + "-wal"), File(database.path + "-shm"), File(database.path + "-journal")
        ).filter { it.exists() }
        val sentinelBytes = sentinel.toByteArray(Charsets.UTF_8)
        artifacts.forEach { file ->
            assertFalse("Plaintext sentinel leaked into ${file.name}", containsBytes(file.readBytes(), sentinelBytes))
        }

        val reopened = LoccoDatabase.create(context)
        try { assertEquals(listOf(session), reopened.readSessions()) } finally { reopened.close() }
    }

    @Test
    fun notificationObservationIsRedactedDeduplicatedAndStoredEncrypted() {
        val packageSentinel = "com.locco.observer.sentinel"
        val dedupe = "a".repeat(64)
        val first = LoccoDatabase.create(context)
        try {
            first.recordNotificationObservation(
                id = "observation-1", dedupeKey = dedupe, sourcePackage = packageSentinel,
                occurredAt = 1_800_000_000_100L, receivedAt = 1_800_000_000_200L, category = "message"
            )
            first.recordNotificationObservation(
                id = "observation-2", dedupeKey = dedupe, sourcePackage = packageSentinel,
                occurredAt = 1_800_000_000_100L, receivedAt = 1_800_000_000_300L, category = "message"
            )
            val events = first.readObservations()
            assertEquals(1, events.size)
            assertEquals(packageSentinel, events.single().sourcePackage)
            assertEquals("notification_posted", events.single().eventType)
            assertEquals("android_notification_listener", events.single().acquisitionMethod)
            assertTrue(events.single().redactedFields.contains("notification_text"))
        } finally { first.close() }

        assertFalse(containsBytes(database.readBytes(), packageSentinel.toByteArray(Charsets.UTF_8)))
        val reopened = LoccoDatabase.create(context)
        try {
            assertEquals(1, reopened.readObservations().size)
            assertEquals(packageSentinel, reopened.readObservations().single().sourcePackage)
        } finally { reopened.close() }
    }

    @Test
    fun optedInNotificationContentPersistsEncryptedAndCanBeInspectedAfterReopen() {
        val sentinel = "LOCCO_NOTIFICATION_EVIDENCE_FIXTURE_93a1"
        val content = checkNotNull(NotificationContentCapture.capture("Message received", sentinel))
        val first = LoccoDatabase.create(context)
        try {
            first.recordNotificationObservation(
                id = "content-observation-1",
                dedupeKey = "c".repeat(64),
                sourcePackage = "com.locco.content.fixture",
                occurredAt = 1_800_000_000_100L,
                receivedAt = 1_800_000_000_200L,
                category = "message",
                content = content
            )
            val event = first.readObservations().single()
            assertEquals("Message received", event.contentTitle)
            assertEquals(sentinel, event.contentText)
            assertEquals(content.contentHash, event.contentHash)
            assertFalse(event.redactedFields.contains("notification_text"))
        } finally {
            first.close()
        }

        assertFalse("Notification content must not leak into the database file",
            containsBytes(database.readBytes(), sentinel.toByteArray(Charsets.UTF_8)))
        val reopened = LoccoDatabase.create(context)
        try {
            val event = reopened.readObservations().single()
            assertEquals("Message received", event.contentTitle)
            assertEquals(sentinel, event.contentText)
            assertEquals(content.contentHash, event.contentHash)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun usageLifecycleEventsAreDeduplicatedAndSurviveReopen() {
        val first = LoccoDatabase.create(context)
        try {
            first.recordUsageObservation(
                id = "usage-1", dedupeKey = "b".repeat(64), sourcePackage = "com.locco.usage.fixture",
                eventType = "app_foregrounded", occurredAt = 1_800_000_000_100L, receivedAt = 1_800_000_000_200L
            )
            first.recordUsageObservation(
                id = "usage-2", dedupeKey = "b".repeat(64), sourcePackage = "com.locco.usage.fixture",
                eventType = "app_foregrounded", occurredAt = 1_800_000_000_100L, receivedAt = 1_800_000_000_300L
            )
            assertEquals(1, first.readUsageObservations().size)
            assertEquals("android_usage_events", first.readUsageObservations().single().acquisitionMethod)
        } finally { first.close() }
        val reopened = LoccoDatabase.create(context)
        try {
            val event = reopened.readUsageObservations().single()
            assertEquals("app_foregrounded", event.eventType)
            assertEquals("com.locco.usage.fixture", event.sourcePackage)
        } finally { reopened.close() }
    }

    @Test
    fun schemaV7ToV9UpgradePreservesExistingRowsAndStoresEncryptedUiEvidence() {
        val session = Session(
            "v7-preserved-session", "Legacy session", 100L,
            listOf(Note("v7-preserved-note", "Keep this existing note", 101L))
        )
        val oldNotificationContent = checkNotNull(
            NotificationContentCapture.capture("Old notification", "Preserve this notification body")
        )
        val first = LoccoDatabase.create(context)
        try {
            first.replaceSessions(listOf(session))
            first.recordNotificationObservation(
                id = "v7-preserved-notification",
                dedupeKey = "a".repeat(64),
                sourcePackage = "com.locco.migration.fixture",
                occurredAt = 102L,
                receivedAt = 103L,
                category = "message",
                content = oldNotificationContent
            )
            // Recreate a genuine schema-v7 starting point: keep every v7 row but
            // remove additive v8 and v9 tables before restoring SQLite's user_version.
            first.writableDatabase.execSQL("DROP TABLE capture_classification_evidence")
            first.writableDatabase.execSQL("DROP TABLE capture_classifications")
            first.writableDatabase.execSQL("DROP TABLE app_ui_observations")
            first.writableDatabase.execSQL("PRAGMA user_version=7")
        } finally {
            first.close()
        }

        val reopened = LoccoDatabase.create(context)
        try {
            assertEquals(listOf(session), reopened.readSessions())
            val oldNotification = reopened.readObservations().single()
            assertEquals("v7-preserved-notification", oldNotification.id)
            assertEquals("Old notification", oldNotification.contentTitle)
            assertEquals("Preserve this notification body", oldNotification.contentText)
            assertEquals(oldNotificationContent.contentHash, oldNotification.contentHash)

            val sentinel = "LOCCO_UI_EVIDENCE_MIGRATION_SENTINEL_72a9"
            val uiRecord = UiObservationRecord(
                id = "v8-ui-event",
                dedupeKey = "b".repeat(64),
                sourcePackage = "com.locco.ui.fixture",
                eventType = "control_clicked",
                occurredAt = 200L,
                receivedAt = 201L,
                screenClass = null,
                targetLabel = "Continue",
                targetClass = "android.widget.Button",
                contentText = "Checkout screen\nButton: $sentinel",
                contentHash = "c".repeat(64),
                redactedFields = listOf("password_nodes_excluded"),
                snapshotStatus = "partial"
            )
            reopened.recordUiObservation(uiRecord)
            val uiEvent = reopened.readObservations().first { it.id == uiRecord.id }
            assertEquals("control_clicked", uiEvent.eventType)
            assertEquals("Continue", uiEvent.targetLabel)
            assertEquals("android.widget.Button", uiEvent.targetClass)
            assertEquals("partial", uiEvent.snapshotStatus)
            assertTrue(uiEvent.contentText!!.contains(sentinel))
            assertTrue(uiEvent.redactedFields.contains("password_nodes_excluded"))
        } finally {
            reopened.close()
        }

        assertFalse(
            "Accessible UI content must never appear in plaintext database files",
            containsBytes(database.readBytes(), "LOCCO_UI_EVIDENCE_MIGRATION_SENTINEL_72a9".toByteArray(Charsets.UTF_8))
        )
        val afterProcessRestart = LoccoDatabase.create(context)
        try {
            assertEquals(listOf(session), afterProcessRestart.readSessions())
            assertEquals(2, afterProcessRestart.readObservations().size)
            assertEquals(
                "LOCCO_UI_EVIDENCE_MIGRATION_SENTINEL_72a9",
                afterProcessRestart.readObservations().first { it.id == "v8-ui-event" }
                    .contentText!!.substringAfter("Button: ")
            )
        } finally {
            afterProcessRestart.close()
        }
    }

    @Test
    fun schemaV8ToV9UpgradePreservesDataAndStoresAppendOnlyClassificationsEncrypted() {
        val session = Session(
            "v8-preserved-session", "Before typed capture", 100L,
            listOf(Note("v8-preserved-note", "Keep this existing note", 101L))
        )
        val source = SourceEntry(
            "v8-preserved-source", "android_share", null, "Shared content", 102L
        )
        val primaryEvidence = EvidenceEntry(
            "v8-primary-evidence", source.id, "Ambiguous shared content", null, 103L
        )
        val supportingEvidence = EvidenceEntry(
            "v8-supporting-evidence", source.id, "Supporting source excerpt", null, 104L
        )

        val first = LoccoDatabase.create(context)
        try {
            first.replaceSessions(listOf(session))
            first.storeSourceWithEvidence(source, primaryEvidence)
            first.insertEvidence(supportingEvidence)
            first.recordNotificationObservation(
                id = "v8-preserved-notification",
                dedupeKey = "d".repeat(64),
                sourcePackage = "com.locco.migration.fixture",
                occurredAt = 105L,
                receivedAt = 106L,
                category = "message"
            )
            first.writableDatabase.execSQL("DROP TABLE capture_classification_evidence")
            first.writableDatabase.execSQL("DROP TABLE capture_classifications")
            first.writableDatabase.execSQL("PRAGMA user_version=8")
        } finally {
            first.close()
        }

        val reopened = LoccoDatabase.create(context)
        try {
            assertEquals(9, NativeBridge.databaseSchemaVersion())
            assertEquals(listOf(session), reopened.readSessions())
            assertEquals(listOf(supportingEvidence, primaryEvidence), reopened.readEvidenceForSource(source.id))
            assertEquals("v8-preserved-notification", reopened.readObservations().single().id)

            val unclassifiedReason = "Shared content has no reliable semantic type."
            reopened.writableDatabase.execSQL(
                "INSERT INTO capture_classifications(id,evidence_id,revision,schema_version,target_kind,payload_json,method,confidence_basis_points,review_state,reason,created_at) " +
                    "VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                arrayOf(
                    "v9-unclassified", primaryEvidence.id, 1, 1, null, null, null, null,
                    "needs_review", unclassifiedReason, 200L
                )
            )

            val offerSentinel = "V9_TYPED_OFFER_PAYLOAD_SENTINEL_83f2"
            val offerJson = """{"issuer":"Provider","description":"A specific offer $offerSentinel","evidence_ids":["${primaryEvidence.id}","${supportingEvidence.id}"]}"""
            reopened.writableDatabase.execSQL(
                "INSERT INTO capture_classifications(id,evidence_id,revision,schema_version,target_kind,payload_json,method,confidence_basis_points,review_state,reason,created_at) " +
                    "VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                arrayOf(
                    "v9-offer-suggestion", primaryEvidence.id, 2, 1, "offer", offerJson,
                    "model_suggestion", 9200, "needs_review",
                    "Candidate requires explicit user confirmation.", 201L
                )
            )
            reopened.writableDatabase.execSQL(
                "INSERT INTO capture_classification_evidence(classification_id,evidence_id,relation_kind) VALUES(?,?,?)",
                arrayOf("v9-offer-suggestion", supportingEvidence.id, "supporting")
            )

            val unclassified = reopened.readableDatabase.rawQuery(
                "SELECT target_kind,review_state,reason FROM capture_classifications WHERE id='v9-unclassified'",
                null
            ).use { cursor ->
                check(cursor.moveToFirst())
                Triple(if (cursor.isNull(0)) null else cursor.getString(0), cursor.getString(1), cursor.getString(2))
            }
            assertEquals(null, unclassified.first)
            assertEquals("needs_review", unclassified.second)
            assertEquals(unclassifiedReason, unclassified.third)

            assertThrows(RuntimeException::class.java) {
                reopened.writableDatabase.execSQL(
                    "UPDATE capture_classifications SET review_state='confirmed' WHERE id='v9-unclassified'"
                )
            }
            assertThrows(RuntimeException::class.java) {
                reopened.writableDatabase.execSQL(
                    "INSERT INTO capture_classifications(id,evidence_id,revision,schema_version,target_kind,payload_json,method,confidence_basis_points,review_state,reason,created_at) " +
                        "VALUES('v9-invalid-confirmed','${primaryEvidence.id}',3,1,NULL,NULL,NULL,NULL,'confirmed','No type',202)"
                )
            }
            assertThrows(RuntimeException::class.java) {
                reopened.writableDatabase.execSQL(
                    "INSERT INTO capture_classification_evidence(classification_id,evidence_id,relation_kind) " +
                        "VALUES('v9-offer-suggestion','missing-evidence','supporting')"
                )
            }
        } finally {
            reopened.close()
        }

        val offerSentinel = "V9_TYPED_OFFER_PAYLOAD_SENTINEL_83f2"
        val encryptedBytes = database.readBytes()
        assertFalse(
            "Classification payloads must remain encrypted at rest",
            containsBytes(encryptedBytes, offerSentinel.toByteArray(Charsets.UTF_8))
        )

        val afterProcessRestart = LoccoDatabase.create(context)
        try {
            assertEquals(listOf(session), afterProcessRestart.readSessions())
            val rows = afterProcessRestart.readableDatabase.rawQuery(
                "SELECT target_kind,review_state FROM capture_classifications ORDER BY revision",
                null
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add((if (cursor.isNull(0)) null else cursor.getString(0)) to cursor.getString(1))
                    }
                }
            }
            assertEquals(listOf(null to "needs_review", "offer" to "needs_review"), rows)
            val storedOfferPayload = afterProcessRestart.readableDatabase.rawQuery(
                "SELECT payload_json FROM capture_classifications WHERE id='v9-offer-suggestion'",
                null
            ).use { cursor ->
                check(cursor.moveToFirst())
                cursor.getString(0)
            }
            assertTrue(storedOfferPayload.contains(offerSentinel))
            val supportingIds = afterProcessRestart.readableDatabase.rawQuery(
                "SELECT evidence_id FROM capture_classification_evidence WHERE classification_id='v9-offer-suggestion'",
                null
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
            assertEquals(listOf(supportingEvidence.id), supportingIds)
            assertEquals(2, afterProcessRestart.readEvidenceForSource(source.id).size)
        } finally {
            afterProcessRestart.close()
        }
    }

    @Test
    fun sourcesAndEvidencePersistAcrossReopenAndCascadeOnSourceDelete() {
        val source = SourceEntry("source-evidence-roundtrip", "web_page", "https://example.test/article",
            "Fixture article", 1_800_000_000_000L)
        val excerptEvidence = EvidenceEntry("evidence-excerpt", source.id, "A preserved factual excerpt", null, 1_800_000_000_100L)
        val hashEvidence = EvidenceEntry("evidence-hash", source.id, null, "sha256:" + "c".repeat(64), 1_800_000_000_200L)

        val first = LoccoDatabase.create(context)
        first.insertSource(source)
        first.insertEvidence(excerptEvidence)
        first.insertEvidence(hashEvidence)
        assertEquals(listOf(source), first.readSources())
        assertEquals(listOf(hashEvidence, excerptEvidence), first.readEvidenceForSource(source.id))
        first.close()

        val reopened = LoccoDatabase.create(context)
        try {
            assertEquals(listOf(source), reopened.readSources())
            assertEquals(listOf(hashEvidence, excerptEvidence), reopened.readEvidenceForSource(source.id))
            assertTrue(reopened.deleteSource(source.id))
            assertTrue(reopened.readSources().isEmpty())
            assertTrue(reopened.readEvidenceForSource(source.id).isEmpty())
            assertFalse(reopened.deleteSource(source.id))
        } finally { reopened.close() }
    }

    @Test
    fun timelineCursorPagesStableOrderAndJoinedSourceMetadataWithoutDuplicates() {
        val db = LoccoDatabase.create(context)
        try {
            val sourceA = SourceEntry("timeline-source-a", "web_page", "https://a.test", "Source A", 10L)
            val sourceB = SourceEntry("timeline-source-b", "document", null, "Source B", 11L)
            db.insertSource(sourceA)
            db.insertSource(sourceB)
            db.insertEvidence(EvidenceEntry("timeline-01", sourceA.id, "newest", null, 100L))
            db.insertEvidence(EvidenceEntry("timeline-02a", sourceB.id, "same-time A", null, 90L))
            db.insertEvidence(EvidenceEntry("timeline-02b", sourceA.id, "same-time B", null, 90L))
            db.insertEvidence(EvidenceEntry("timeline-03", sourceB.id, "oldest", null, 80L))
            val first = db.readTimelinePage(limit = 2)
            assertEquals(listOf("timeline-01", "timeline-02a"), first.entries.map { it.evidence.id })
            assertEquals(sourceA, first.entries.first().source)
            assertEquals(sourceB, first.entries[1].source)
            assertEquals(TimelineCursor(90L, "timeline-02a"), first.nextCursor)
            val second = db.readTimelinePage(limit = 2, cursor = first.nextCursor)
            assertEquals(listOf("timeline-02b", "timeline-03"), second.entries.map { it.evidence.id })
            assertEquals(null, second.nextCursor)
            assertEquals(4, (first.entries + second.entries).map { it.evidence.id }.distinct().size)
        } finally { db.close() }
    }

    @Test
    fun capturedTextPersistsEncryptedWithProvenanceAndAppearsInTimelineAfterReopen() {
        val sentinel = "LOCCO_CAPTURE_FIXTURE_81d4"
        val prepared = CaptureKernel.prepare(
            text = sentinel, title = "Shared fixture", locator = "https://example.test/fixture",
            capturedAt = 1_800_000_000_321L, sourceId = "capture-source-v1",
            evidenceId = "capture-evidence-v1", sourceKind = "shared_text"
        )!!
        val first = LoccoDatabase.create(context)
        try {
            first.storeSourceWithEvidence(prepared.source, prepared.evidence)
            assertEquals(1, first.readTimelinePage(limit = 10).entries.size)
        } finally { first.close() }

        assertFalse(containsBytes(database.readBytes(), sentinel.toByteArray(Charsets.UTF_8)))
        val reopened = LoccoDatabase.create(context)
        try {
            val page = reopened.readTimelinePage(limit = 10)
            assertEquals(1, page.entries.size)
            assertEquals(sentinel, page.entries.single().evidence.excerpt)
            assertEquals("shared_text", page.entries.single().source.kind)
            assertEquals("Shared fixture", page.entries.single().source.title)
            assertEquals("https://example.test/fixture", page.entries.single().source.locator)
            assertTrue(page.entries.single().evidence.contentHash!!.startsWith("sha256:"))
            assertEquals(null, page.nextCursor)
        } finally { reopened.close() }
    }

    @Test
    fun evidenceRequiresPayloadAndAnExistingSource() {
        assertThrows(IllegalArgumentException::class.java) {
            EvidenceEntry("empty-evidence", "source-missing", null, null, 1L)
        }
        val db = LoccoDatabase.create(context)
        try {
            assertThrows(RuntimeException::class.java) {
                db.insertEvidence(EvidenceEntry("orphan-evidence", "missing-source", "excerpt", null, 1L))
            }
        } finally { db.close() }
    }

    @Test
    fun sourceAndFirstEvidenceAreCommittedAtomically() {
        val db = LoccoDatabase.create(context)
        try {
            val original = SourceEntry("source-original", "web_page", null, null, 1L)
            db.insertSource(original)
            db.insertEvidence(EvidenceEntry("evidence-unique", original.id, "existing", null, 2L))
            val attemptedSource = SourceEntry("source-should-rollback", "web_page", null, null, 3L)
            val conflictingEvidence = EvidenceEntry("evidence-unique", attemptedSource.id, "conflict", null, 4L)
            assertThrows(RuntimeException::class.java) {
                db.storeSourceWithEvidence(attemptedSource, conflictingEvidence)
            }
            assertTrue(db.readSources().none { it.id == attemptedSource.id })
            assertEquals(1, db.readEvidenceForSource(original.id).size)
        } finally { db.close() }
    }

    @Test
    fun sessionNoteCapturePersistsSessionEvidenceAndSourceLinkAcrossReopen() {
        val sentinel = "LOCCO_SESSION_CAPTURE_39A2"
        val emptySession = Session("session-capture-linked", "New session", 100L, emptyList())
        val capturedSession = SessionKernel.capture(emptySession, sentinel, 200L, "session-note-linked", emptySession.id)!!
        val note = capturedSession.notes.single()
        val prepared = CaptureKernel.prepare(
            text = sentinel, title = "Session source", locator = "https://example.test/session",
            capturedAt = note.time, sourceId = "session-source-linked", evidenceId = "session-evidence-linked"
        )!!

        val first = LoccoDatabase.create(context)
        try {
            first.insertSession(emptySession)
            first.storeSessionNoteWithEvidence(capturedSession, note, prepared.source, prepared.evidence)
            assertEquals(listOf(capturedSession), first.readSessions())
            assertEquals(listOf(prepared.source), first.readSourcesForNote(note.id))
            assertEquals(listOf(prepared.evidence), first.readEvidenceForSource(prepared.source.id))
        } finally { first.close() }

        assertFalse(containsBytes(database.readBytes(), sentinel.toByteArray(Charsets.UTF_8)))
        val reopened = LoccoDatabase.create(context)
        try {
            assertEquals(listOf(capturedSession), reopened.readSessions())
            assertEquals(listOf(prepared.source), reopened.readSourcesForNote(note.id))
            assertEquals(listOf(prepared.evidence), reopened.readEvidenceForSource(prepared.source.id))
        } finally { reopened.close() }
    }

    @Test
    fun sessionNotesPreserveAppendOrderWhenCaptureTimesMatchAcrossReopen() {
        val emptySession = Session("session-equal-time", "New session", 100L, emptyList())
        var current = emptySession
        val first = LoccoDatabase.create(context)
        try {
            first.insertSession(emptySession)
            listOf("first note", "second note", "third note").forEachIndexed { index, text ->
                current = SessionKernel.capture(
                    current, text, 200L, "equal-time-note-$index", emptySession.id
                )!!
                val note = current.notes.last()
                val source = SourceEntry(
                    "equal-time-source-$index", "manual_text", null, "Source $index", note.time
                )
                val evidence = EvidenceEntry(
                    "equal-time-evidence-$index", source.id, note.text, null, note.time
                )
                first.storeSessionNoteWithEvidence(current, note, source, evidence)
            }
            assertEquals(
                listOf("first note", "second note", "third note"),
                first.readSessions().single().notes.map { it.text }
            )
        } finally { first.close() }

        val reopened = LoccoDatabase.create(context)
        try {
            assertEquals(
                listOf("first note", "second note", "third note"),
                reopened.readSessions().single().notes.map { it.text }
            )
        } finally { reopened.close() }
    }

    @Test
    fun sessionNoteCaptureRollsBackAllRecordsWhenEvidenceInsertFails() {
        val db = LoccoDatabase.create(context)
        try {
            val existingSource = SourceEntry("rollback-existing-source", "manual_text", null, "Existing", 1L)
            db.insertSource(existingSource)
            db.insertEvidence(EvidenceEntry("rollback-duplicate-evidence", existingSource.id, "existing", null, 2L))
            val emptySession = Session("rollback-new-session", "New session", 3L, emptyList())
            val nextSession = SessionKernel.capture(emptySession, "New note", 4L, "rollback-new-note", emptySession.id)!!
            val note = nextSession.notes.single()
            val attemptedSource = SourceEntry("rollback-new-source", "manual_text", null, "New", 4L)
            val attemptedEvidence = EvidenceEntry("rollback-duplicate-evidence", attemptedSource.id, "New note", null, 4L)
            assertThrows(RuntimeException::class.java) {
                db.storeSessionNoteWithEvidence(nextSession, note, attemptedSource, attemptedEvidence)
            }
            assertTrue(db.readSessions().none { it.id == emptySession.id })
            assertTrue(db.readSources().none { it.id == attemptedSource.id })
            assertTrue(db.readSourcesForNote(note.id).isEmpty())
            assertEquals(1, db.readEvidenceForSource(existingSource.id).size)
        } finally { db.close() }
    }
    @Test
    fun sessionListUsesStableIdOrderingAndNotesPreserveInsertionOrderForEqualTimestamps() {
        val sessionZ = Session("session-z", "Z", 100L, listOf(Note("note-z", "Z note", 200L)))
        val sessionA = Session("session-a", "A", 100L, listOf(Note("note-z2", "Z2 note", 200L), Note("note-a", "A note", 200L)))
        val db = LoccoDatabase.create(context)
        try {
            db.replaceSessions(listOf(sessionZ, sessionA))
            assertEquals(listOf("session-a", "session-z"), db.readSessions().map { it.id })
            assertEquals(listOf("note-z2", "note-a"), db.readSessions().first().notes.map { it.id })
        } finally { db.close() }
    }
    @Test
    fun sessionEvidenceExcerptMustMatchTheNote() {
        val db = LoccoDatabase.create(context)
        try {
            val session = Session("session-mismatch", "Session", 1L, listOf(Note("note-mismatch", "Actual note", 2L)))
            val note = session.notes.single()
            val source = SourceEntry("source-mismatch", "manual_text", null, "Source", 2L)
            val evidence = EvidenceEntry("evidence-mismatch", source.id, "Different text", null, 2L)
            assertThrows(IllegalArgumentException::class.java) {
                db.storeSessionNoteWithEvidence(session, note, source, evidence)
            }
            assertTrue(db.readSessions().isEmpty())
            assertTrue(db.readSources().isEmpty())
            assertTrue(db.readSourcesForNote(note.id).isEmpty())
        } finally { db.close() }
    }
    @Test
    fun legacySessionsAreVerifiedInEncryptedStoreBeforePlaintextPreferenceIsRemoved() {
        val prefs = context.getSharedPreferences("locco_core_v1", Context.MODE_PRIVATE)
        val legacyJson = """[{"id":"legacy-session-01","title":"Imported session","time":123,"notes":[{"id":"legacy-note-01","text":"legacy private text","time":456}]}]"""
        assertTrue(prefs.edit().putString("sessions", legacyJson).putString("unrelated", "keep-me").commit())

        val expected = Session(
            "legacy-session-01", "Imported session", 123L,
            listOf(Note("legacy-note-01", "legacy private text", 456L))
        )
        val first = LoccoDatabase.create(context)
        try {
            assertEquals(listOf(expected), first.readSessions())
        } finally { first.close() }

        assertFalse(prefs.contains("sessions"))
        assertEquals("keep-me", prefs.getString("unrelated", null))
        assertFalse(containsBytes(database.readBytes(), "legacy private text".toByteArray(Charsets.UTF_8)))

        // Simulate a crash after the encrypted commit but before preference cleanup.
        assertTrue(prefs.edit().putString("sessions", legacyJson).commit())
        val reopened = LoccoDatabase.create(context)
        try {
            assertEquals(listOf(expected), reopened.readSessions())
        } finally { reopened.close() }
        assertFalse(prefs.contains("sessions"))
    }

    @Test
    fun malformedLegacySessionsFailClosedAndPreserveOriginalPreference() {
        val prefs = context.getSharedPreferences("locco_core_v1", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().putString("sessions", "{not-json").commit())

        assertThrows(IllegalStateException::class.java) {
            LoccoDatabase.create(context)
        }
        assertEquals("{not-json", prefs.getString("sessions", null))

        val invalidShape = """[{"id":"legacy-shape","title":"Bad notes","time":1,"notes":"not-an-array"}]"""
        assertTrue(prefs.edit().putString("sessions", invalidShape).commit())
        assertThrows(IllegalStateException::class.java) {
            LoccoDatabase.create(context)
        }
        assertEquals(invalidShape, prefs.getString("sessions", null))
    }

    private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        var start = 0
        val lastStart = haystack.size - needle.size
        while (start <= lastStart) {
            var offset = 0
            while (offset < needle.size && haystack[start + offset] == needle[offset]) {
                offset++
            }
            if (offset == needle.size) return true
            start++
        }
        return false
    }

    private fun clearState() {
        database.delete()
        File(database.path + "-wal").delete()
        File(database.path + "-shm").delete()
        context.deleteSharedPreferences("locco_database_key_v1")
        context.deleteSharedPreferences("locco_core_v1")
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("com.locco.app.database.wrap.v1")
        }
    }
}
