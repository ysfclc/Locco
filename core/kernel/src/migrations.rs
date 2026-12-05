//! Canonical, ordered SQLite migrations owned by the Rust kernel.
//!
//! Platform adapters execute these statements inside their database transaction.
//! They must not define or mutate the schema independently.

pub const SCHEMA_VERSION: u32 = 9;

const V1: &[&str] = &[
    "CREATE TABLE sessions (id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, created_at INTEGER NOT NULL)",
    "CREATE TABLE notes (id TEXT PRIMARY KEY NOT NULL, session_id TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE, content TEXT NOT NULL, created_at INTEGER NOT NULL)",
    "CREATE INDEX notes_session_time ON notes(session_id, created_at)",
    "CREATE TABLE sources (id TEXT PRIMARY KEY NOT NULL, kind TEXT NOT NULL, uri TEXT, title TEXT, captured_at INTEGER NOT NULL, metadata_json TEXT NOT NULL DEFAULT '{}')",
    "CREATE TABLE entities (id TEXT PRIMARY KEY NOT NULL, kind TEXT NOT NULL, canonical_name TEXT NOT NULL, description TEXT, created_at INTEGER NOT NULL, metadata_json TEXT NOT NULL DEFAULT '{}')",
    "CREATE TABLE entity_relations (id TEXT PRIMARY KEY NOT NULL, from_entity_id TEXT NOT NULL REFERENCES entities(id) ON DELETE CASCADE, relation_type TEXT NOT NULL, to_entity_id TEXT NOT NULL REFERENCES entities(id) ON DELETE CASCADE, created_at INTEGER NOT NULL, metadata_json TEXT NOT NULL DEFAULT '{}')",
    "CREATE INDEX entity_relations_from ON entity_relations(from_entity_id)",
    "CREATE INDEX entity_relations_to ON entity_relations(to_entity_id)",
    "CREATE TABLE kernel_events (id TEXT PRIMARY KEY NOT NULL, event_type TEXT NOT NULL, occurred_at INTEGER NOT NULL, payload_json TEXT NOT NULL DEFAULT '{}')",
];

const V2: &[&str] = &[
    "CREATE TABLE note_sources (note_id TEXT NOT NULL REFERENCES notes(id) ON DELETE CASCADE, source_id TEXT NOT NULL REFERENCES sources(id) ON DELETE CASCADE, excerpt TEXT, attached_at INTEGER NOT NULL, PRIMARY KEY(note_id, source_id), CHECK(excerpt IS NOT NULL OR length(source_id) > 0))",
    "CREATE INDEX note_sources_source_time ON note_sources(source_id, attached_at)",
];

/// Minimal v3 Android notification receipts. v7 adds separately opted-in,
/// bounded title/text columns; actions, extras and raw Notification payloads remain excluded.
const V3: &[&str] = &[
    "CREATE TABLE app_observations (id TEXT PRIMARY KEY NOT NULL CHECK(length(id) BETWEEN 1 AND 128), dedupe_key TEXT NOT NULL UNIQUE CHECK(length(dedupe_key)=64), source_package TEXT NOT NULL CHECK(length(source_package) BETWEEN 3 AND 255), event_type TEXT NOT NULL CHECK(event_type IN ('notification_posted')), occurred_at INTEGER NOT NULL CHECK(occurred_at >= 0), received_at INTEGER NOT NULL CHECK(received_at >= 0), acquisition_method TEXT NOT NULL CHECK(acquisition_method='android_notification_listener'), category TEXT CHECK(category IS NULL OR length(category) <= 80), redacted_fields_json TEXT NOT NULL DEFAULT '[\"notification_text\",\"notification_title\",\"notification_extras\"]')",
    "CREATE INDEX app_observations_received ON app_observations(received_at DESC)",
    "CREATE INDEX app_observations_source_time ON app_observations(source_package, occurred_at DESC)",
];

const V4: &[&str] = &[
    "CREATE TABLE app_usage_events (id TEXT PRIMARY KEY NOT NULL CHECK(length(id) BETWEEN 1 AND 128), dedupe_key TEXT NOT NULL UNIQUE CHECK(length(dedupe_key)=64), source_package TEXT NOT NULL CHECK(length(source_package) BETWEEN 3 AND 255), event_type TEXT NOT NULL CHECK(event_type IN ('app_foregrounded','app_backgrounded')), occurred_at INTEGER NOT NULL CHECK(occurred_at >= 0), received_at INTEGER NOT NULL CHECK(received_at >= 0), acquisition_method TEXT NOT NULL CHECK(acquisition_method='android_usage_events'))",
    "CREATE INDEX app_usage_events_received ON app_usage_events(received_at DESC)",
    "CREATE INDEX app_usage_events_source_time ON app_usage_events(source_package, occurred_at DESC)",
];

const V5: &[&str] = &[
    "CREATE TABLE evidence (id TEXT PRIMARY KEY NOT NULL CHECK(length(id) BETWEEN 1 AND 128), source_id TEXT NOT NULL REFERENCES sources(id) ON DELETE CASCADE, excerpt TEXT, content_hash TEXT, captured_at INTEGER NOT NULL CHECK(captured_at >= 0), CHECK((excerpt IS NOT NULL AND length(excerpt) > 0) OR (content_hash IS NOT NULL AND length(content_hash) > 0)))",
    "CREATE INDEX evidence_source_time ON evidence(source_id, captured_at DESC)",
];

/// Explicit per-session order; timestamps alone cannot order captures in the same millisecond.
const V6: &[&str] = &[
    "ALTER TABLE notes ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0",
    "UPDATE notes SET sort_order = (SELECT COUNT(*) FROM notes AS prior WHERE prior.session_id = notes.session_id AND (prior.created_at < notes.created_at OR (prior.created_at = notes.created_at AND prior.id < notes.id)))",
    "CREATE UNIQUE INDEX notes_session_sort_order ON notes(session_id, sort_order)",
];

/// Bounded, explicitly opted-in notification content for inspectable source evidence.
const V7: &[&str] = &[
    "ALTER TABLE app_observations ADD COLUMN content_title TEXT CHECK(content_title IS NULL OR length(content_title) <= 512)",
    "ALTER TABLE app_observations ADD COLUMN content_text TEXT CHECK(content_text IS NULL OR length(content_text) <= 7680)",
    "ALTER TABLE app_observations ADD COLUMN content_hash TEXT CHECK(content_hash IS NULL OR length(content_hash) = 64)",
];

/// Separate, bounded evidence ledger for opt-in visible UI observations.
/// Notification v3/v7 constraints remain untouched for backwards compatibility.
const V8: &[&str] = &[
    "CREATE TABLE app_ui_observations (id TEXT PRIMARY KEY NOT NULL CHECK(length(id) BETWEEN 1 AND 128), dedupe_key TEXT NOT NULL UNIQUE CHECK(length(dedupe_key)=64), source_package TEXT NOT NULL CHECK(length(source_package) BETWEEN 3 AND 255), event_type TEXT NOT NULL CHECK(event_type IN ('screen_state_changed','control_clicked','container_scrolled')), occurred_at INTEGER NOT NULL CHECK(occurred_at >= 0), received_at INTEGER NOT NULL CHECK(received_at >= 0), acquisition_method TEXT NOT NULL CHECK(acquisition_method='android_accessibility_service'), screen_class TEXT CHECK(screen_class IS NULL OR length(screen_class) <= 255), target_label TEXT CHECK(target_label IS NULL OR length(target_label) <= 512), target_class TEXT CHECK(target_class IS NULL OR length(target_class) <= 255), content_text TEXT CHECK(content_text IS NULL OR length(content_text) <= 8192), content_hash TEXT CHECK(content_hash IS NULL OR length(content_hash)=64), redacted_fields_json TEXT NOT NULL DEFAULT '[]', snapshot_status TEXT NOT NULL CHECK(snapshot_status IN ('available','partial','unavailable')))",
    "CREATE INDEX app_ui_observations_received ON app_ui_observations(received_at DESC)",
    "CREATE INDEX app_ui_observations_source_time ON app_ui_observations(source_package, occurred_at DESC)",
];

/// Append-only typed semantic interpretations. Original evidence is never relabelled.
/// SQL enforces envelope/revision invariants; Rust validates type-specific payload fields before writes.
/// Legacy v8 evidence is intentionally not backfilled or relabelled by this migration.
/// Review and revision indexes support pending-item retrieval without rewriting history.
const V9: &[&str] = &[
    "CREATE TABLE capture_classifications (id TEXT PRIMARY KEY NOT NULL CHECK(length(id) BETWEEN 1 AND 128), evidence_id TEXT NOT NULL REFERENCES evidence(id) ON DELETE CASCADE, revision INTEGER NOT NULL CHECK(revision > 0), schema_version INTEGER NOT NULL CHECK(schema_version = 1), target_kind TEXT CHECK(target_kind IS NULL OR target_kind IN ('note','link','message','document','offer')), payload_json TEXT CHECK(payload_json IS NULL OR length(CAST(payload_json AS BLOB)) <= 65536), method TEXT CHECK(method IS NULL OR method IN ('explicit_user','deterministic_rule','structured_source','model_suggestion')), confidence_basis_points INTEGER CHECK(confidence_basis_points IS NULL OR confidence_basis_points BETWEEN 0 AND 10000), review_state TEXT NOT NULL CHECK(review_state IN ('needs_review','confirmed','rejected')), reason TEXT CHECK(reason IS NULL OR length(reason) BETWEEN 1 AND 1024), created_at INTEGER NOT NULL CHECK(created_at >= 0), UNIQUE(evidence_id, revision), CHECK((target_kind IS NULL AND payload_json IS NULL AND method IS NULL AND confidence_basis_points IS NULL AND review_state='needs_review' AND reason IS NOT NULL) OR (target_kind IS NOT NULL AND payload_json IS NOT NULL AND length(payload_json) > 0 AND method IS NOT NULL AND ((method='explicit_user' AND confidence_basis_points IS NULL AND review_state!='needs_review') OR (method!='explicit_user' AND confidence_basis_points IS NOT NULL)) AND (method!='model_suggestion' OR review_state!='confirmed') AND (target_kind!='offer' OR review_state!='confirmed' OR method='explicit_user') AND (review_state='confirmed' OR reason IS NOT NULL))))",
    "CREATE INDEX capture_classifications_review_time ON capture_classifications(review_state, created_at DESC)",
    "CREATE INDEX capture_classifications_evidence_revision ON capture_classifications(evidence_id, revision DESC)",
    "CREATE TABLE capture_classification_evidence (classification_id TEXT NOT NULL REFERENCES capture_classifications(id) ON DELETE CASCADE, evidence_id TEXT NOT NULL REFERENCES evidence(id) ON DELETE CASCADE, relation_kind TEXT NOT NULL CHECK(relation_kind='supporting'), PRIMARY KEY(classification_id, evidence_id))",
    "CREATE INDEX capture_classification_evidence_source ON capture_classification_evidence(evidence_id, classification_id)",
    "CREATE TRIGGER capture_classifications_next_revision BEFORE INSERT ON capture_classifications WHEN NEW.revision != COALESCE((SELECT MAX(revision) + 1 FROM capture_classifications WHERE evidence_id = NEW.evidence_id), 1) BEGIN SELECT RAISE(ABORT, 'classification revision must be the next revision for its evidence'); END",
    "CREATE TRIGGER capture_classifications_no_update BEFORE UPDATE ON capture_classifications BEGIN SELECT RAISE(ABORT, 'capture classifications are immutable; append a new revision'); END",
    "CREATE TRIGGER capture_classification_evidence_no_update BEFORE UPDATE ON capture_classification_evidence BEGIN SELECT RAISE(ABORT, 'classification evidence links are immutable'); END",
    "CREATE TRIGGER capture_classification_evidence_not_primary BEFORE INSERT ON capture_classification_evidence WHEN NEW.evidence_id = (SELECT evidence_id FROM capture_classifications WHERE id=NEW.classification_id) BEGIN SELECT RAISE(ABORT, 'primary evidence is already recorded on the classification'); END",
];

/// Number of SQL statements in one migration version; zero means unsupported.
pub fn migration_statement_count(version: u32) -> u32 {
    match version {
        1 => V1.len() as u32,
        2 => V2.len() as u32,
        3 => V3.len() as u32,
        4 => V4.len() as u32,
        5 => V5.len() as u32,
        6 => V6.len() as u32,
        7 => V7.len() as u32,
        8 => V8.len() as u32,
        9 => V9.len() as u32,
        _ => 0,
    }
}

/// A statement is static, UTF-8, and valid for the indicated migration version.
pub fn migration_statement(version: u32, index: u32) -> Option<&'static str> {
    let statements = match version {
        1 => V1,
        2 => V2,
        3 => V3,
        4 => V4,
        5 => V5,
        6 => V6,
        7 => V7,
        8 => V8,
        9 => V9,
        _ => return None,
    };
    statements.get(index as usize).copied()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn schema_versions_are_sequential_and_supported() {
        assert_eq!(SCHEMA_VERSION, 9);
        assert!(migration_statement_count(1) > 0);
        assert!(migration_statement_count(2) > 0);
        assert!(migration_statement_count(3) > 0);
        assert!(migration_statement_count(4) > 0);
        assert!(migration_statement_count(5) > 0);
        assert!(migration_statement_count(6) > 0);
        assert!(migration_statement_count(7) > 0);
        assert!(migration_statement_count(8) > 0);
        assert!(migration_statement_count(9) > 0);
        assert_eq!(migration_statement_count(10), 0);
    }

    #[test]
    fn every_migration_statement_is_available_and_nonempty() {
        for version in 1..=SCHEMA_VERSION {
            for index in 0..migration_statement_count(version) {
                let statement = migration_statement(version, index).unwrap();
                assert!(!statement.trim().is_empty());
            }
        }
        assert!(migration_statement(2, migration_statement_count(2)).is_none());
        assert!(migration_statement(3, 0)
            .unwrap()
            .contains("dedupe_key TEXT NOT NULL UNIQUE"));
        assert!(migration_statement(4, 0)
            .unwrap()
            .contains("android_usage_events"));
        assert!(migration_statement(5, 0)
            .unwrap()
            .contains("REFERENCES sources(id) ON DELETE CASCADE"));
        assert!(migration_statement(6, 0).unwrap().contains("sort_order"));
        assert!(migration_statement(6, 1).unwrap().contains("COUNT(*)"));
        assert!(migration_statement(6, 2)
            .unwrap()
            .contains("notes_session_sort_order"));
        assert!(migration_statement(6, migration_statement_count(6)).is_none());
        assert!(migration_statement(7, 0).unwrap().contains("content_title"));
        assert!(migration_statement(7, 1).unwrap().contains("content_text"));
        assert!(migration_statement(7, 2).unwrap().contains("content_hash"));
        assert!(migration_statement(7, migration_statement_count(7)).is_none());
        assert!(migration_statement(8, 0)
            .unwrap()
            .contains("app_ui_observations"));
        assert!(migration_statement(8, 0)
            .unwrap()
            .contains("android_accessibility_service"));
        assert!(migration_statement(8, 1)
            .unwrap()
            .contains("app_ui_observations_received"));
        assert!(migration_statement(8, migration_statement_count(8)).is_none());
        assert!(migration_statement(9, 0)
            .unwrap()
            .contains("capture_classifications"));
        assert!(migration_statement(9, 3)
            .unwrap()
            .contains("capture_classification_evidence"));
        assert!(migration_statement(9, migration_statement_count(9)).is_none());
    }

    #[test]
    fn evidence_link_migration_preserves_both_parent_records() {
        let sql = migration_statement(2, 0).unwrap();
        assert!(sql.contains("REFERENCES notes(id) ON DELETE CASCADE"));
        assert!(sql.contains("REFERENCES sources(id) ON DELETE CASCADE"));
        assert!(sql.contains("PRIMARY KEY(note_id, source_id)"));
    }
}
