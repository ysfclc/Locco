#!/usr/bin/env python3
"""Exercise the exact Rust-owned SQLite migration catalogue through ABI v2."""

from __future__ import annotations

import ctypes
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LIBRARY = ROOT / "core" / "target" / "debug" / "liblocco_ffi.so"
if not LIBRARY.is_file():
    raise SystemExit(f"Missing migration FFI library: {LIBRARY}")

ffi = ctypes.CDLL(str(LIBRARY))
ffi.locco_schema_version.restype = ctypes.c_uint32
ffi.locco_migration_statement_count.argtypes = [ctypes.c_uint32]
ffi.locco_migration_statement_count.restype = ctypes.c_uint32
ffi.locco_migration_statement_len.argtypes = [ctypes.c_uint32, ctypes.c_uint32]
ffi.locco_migration_statement_len.restype = ctypes.c_int64
ffi.locco_migration_statement_copy.argtypes = [
    ctypes.c_uint32,
    ctypes.c_uint32,
    ctypes.POINTER(ctypes.c_uint8),
    ctypes.c_size_t,
]
ffi.locco_migration_statement_copy.restype = ctypes.c_int32


def statements(version: int) -> list[str]:
    count = ffi.locco_migration_statement_count(version)
    if count == 0:
        raise AssertionError(f"Missing migration {version}")
    result: list[str] = []
    for index in range(count):
        length = ffi.locco_migration_statement_len(version, index)
        if length <= 0:
            raise AssertionError(f"Invalid statement length at {version}:{index}")
        output = (ctypes.c_uint8 * length)()
        status = ffi.locco_migration_statement_copy(version, index, output, length)
        if status != 0:
            raise AssertionError(f"FFI copy failed at {version}:{index}: {status}")
        result.append(bytes(output).decode("utf-8"))
    return result


def apply(connection: sqlite3.Connection, version: int) -> None:
    for index, statement in enumerate(statements(version)):
        try:
            connection.execute(statement)
        except sqlite3.DatabaseError as error:
            raise AssertionError(
                f"Migration {version}, statement {index} failed: {error}\\n{statement}"
            ) from error


def test_fresh_install() -> None:
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys=ON")
    for version in range(1, ffi.locco_schema_version() + 1):
        apply(connection, version)
    names = {
        row[0]
        for row in connection.execute(
            "SELECT name FROM sqlite_master WHERE type='table'"
        )
    }
    expected = {
        "sessions",
        "notes",
        "sources",
        "entities",
        "entity_relations",
        "kernel_events",
        "note_sources",
        "app_observations",
        "app_usage_events",
        "evidence",
        "app_ui_observations",
        "capture_classifications",
        "capture_classification_evidence",
    }
    assert expected.issubset(names), expected - names
    assert connection.execute(
        "SELECT name FROM sqlite_master WHERE type='index' AND name='note_sources_source_time'"
    ).fetchone()
    assert connection.execute(
        "SELECT name FROM sqlite_master WHERE type='index' AND name='notes_session_sort_order'"
    ).fetchone()
    assert connection.execute(
        "SELECT name FROM sqlite_master WHERE type='index' AND name='capture_classifications_review_time'"
    ).fetchone()
    note_columns = {row[1] for row in connection.execute("PRAGMA table_info(notes)")}
    assert "sort_order" in note_columns


def test_populated_v1_upgrade() -> None:
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys=ON")
    apply(connection, 1)
    connection.execute("INSERT INTO sessions VALUES('s1', 'preserved', 1)")
    connection.execute("INSERT INTO notes VALUES('n1', 's1', 'existing note', 2)")
    connection.execute(
        "INSERT INTO sources(id, kind, captured_at) VALUES('src1', 'web', 3)"
    )

    apply(connection, 2)

    assert connection.execute(
        "SELECT title FROM sessions WHERE id='s1'"
    ).fetchone() == ("preserved",)
    assert connection.execute(
        "SELECT content FROM notes WHERE id='n1'"
    ).fetchone() == ("existing note",)

    connection.execute(
        "INSERT INTO note_sources VALUES('n1', 'src1', 'supporting excerpt', 4)"
    )
    assert connection.execute(
        "SELECT ns.excerpt FROM note_sources ns "
        "JOIN notes n ON n.id=ns.note_id "
        "JOIN sources s ON s.id=ns.source_id"
    ).fetchone() == ("supporting excerpt",)

    try:
        connection.execute(
            "INSERT INTO note_sources VALUES('n1', 'missing', 'orphan', 5)"
        )
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Foreign key accepted a missing source")

    connection.execute("DELETE FROM notes WHERE id='n1'")
    assert connection.execute(
        "SELECT count(*) FROM note_sources"
    ).fetchone() == (0,)


def test_v2_to_v3_upgrade_preserves_kernel_data() -> None:
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys=ON")
    apply(connection, 1)
    apply(connection, 2)
    connection.execute("INSERT INTO sessions VALUES('keep-s1', 'keep me', 7)")
    connection.execute("INSERT INTO notes VALUES('keep-n1', 'keep-s1', 'keep this note', 8)")
    apply(connection, 3)
    assert connection.execute("SELECT title FROM sessions WHERE id='keep-s1'").fetchone() == ("keep me",)
    assert connection.execute("SELECT content FROM notes WHERE id='keep-n1'").fetchone() == ("keep this note",)
    connection.execute(
        "INSERT INTO app_observations(id,dedupe_key,source_package,event_type,occurred_at,received_at,acquisition_method,category) "
        "VALUES('obs1','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','com.example.app','notification_posted',10,11,'android_notification_listener','message')"
    )
    try:
        connection.execute(
            "INSERT INTO app_observations(id,dedupe_key,source_package,event_type,occurred_at,received_at,acquisition_method) "
            "VALUES('obs2','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','com.example.app','notification_posted',10,12,'android_notification_listener')"
        )
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Duplicate observation idempotency key was accepted")
    assert connection.execute("SELECT count(*) FROM app_observations").fetchone() == (1,)


def test_v3_to_v4_usage_events() -> None:
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys=ON")
    for version in range(1, 4):
        apply(connection, version)
    apply(connection, 4)
    key = "b" * 64
    connection.execute(
        "INSERT INTO app_usage_events(id,dedupe_key,source_package,event_type,occurred_at,received_at,acquisition_method) "
        "VALUES('usage1',?,'com.example.app','app_foregrounded',10,11,'android_usage_events')",
        (key,),
    )
    try:
        connection.execute(
            "INSERT INTO app_usage_events(id,dedupe_key,source_package,event_type,occurred_at,received_at,acquisition_method) "
            "VALUES('usage2',?,'com.example.app','app_foregrounded',10,12,'android_usage_events')",
            (key,),
        )
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Duplicate usage event idempotency key was accepted")
    assert connection.execute("SELECT count(*) FROM app_usage_events").fetchone() == (1,)


def test_v4_to_v5_evidence_records() -> None:
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys=ON")
    for version in range(1, 5):
        apply(connection, version)
    connection.execute("INSERT INTO sources(id,kind,captured_at) VALUES('src-e1','web',5)")
    apply(connection, 5)
    connection.execute(
        "INSERT INTO evidence(id,source_id,excerpt,content_hash,captured_at) VALUES('ev1','src-e1','quote',NULL,6)"
    )
    connection.execute(
        "INSERT INTO evidence(id,source_id,excerpt,content_hash,captured_at) VALUES('ev2','src-e1',NULL,'sha256:abc',7)"
    )
    assert connection.execute("SELECT count(*) FROM evidence WHERE source_id='src-e1'").fetchone() == (2,)
    try:
        connection.execute(
            "INSERT INTO evidence(id,source_id,excerpt,content_hash,captured_at) VALUES('ev3','missing',NULL,'sha256:def',8)"
        )
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Evidence accepted a missing source")
    connection.execute("DELETE FROM sources WHERE id='src-e1'")
    assert connection.execute("SELECT count(*) FROM evidence").fetchone() == (0,)


def test_v5_to_v6_note_order() -> None:
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys=ON")
    for version in range(1, 6):
        apply(connection, version)
    connection.execute("INSERT INTO sessions VALUES('ordered-s1', 'ordered', 1)")
    connection.executemany(
        "INSERT INTO notes VALUES(?,?,?,?)",
        [
            ("note-z", "ordered-s1", "same-time Z", 10),
            ("note-a", "ordered-s1", "same-time A", 10),
            ("note-old", "ordered-s1", "older", 9),
        ],
    )

    apply(connection, 6)
    rows = connection.execute(
        "SELECT id,sort_order FROM notes WHERE session_id='ordered-s1' ORDER BY sort_order"
    ).fetchall()
    # Existing v5 rows retain their previous deterministic (created_at,id) display order.
    assert rows == [("note-old", 0), ("note-a", 1), ("note-z", 2)], rows

    connection.execute(
        "INSERT INTO notes(id,session_id,content,created_at,sort_order) "
        "SELECT ?,?,?,?,COALESCE(MAX(sort_order),-1)+1 FROM notes WHERE session_id=?",
        ("note-new", "ordered-s1", "appended", 10, "ordered-s1"),
    )
    assert connection.execute(
        "SELECT id FROM notes WHERE session_id='ordered-s1' ORDER BY sort_order"
    ).fetchall() == [("note-old",), ("note-a",), ("note-z",), ("note-new",)]

    try:
        connection.execute(
            "INSERT INTO notes(id,session_id,content,created_at,sort_order) "
            "VALUES('duplicate-order','ordered-s1','duplicate',11,1)"
        )
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Duplicate per-session note order was accepted")


def test_v6_to_v7_notification_content() -> None:
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys=ON")
    for version in range(1, 7):
        apply(connection, version)
    connection.execute(
        "INSERT INTO app_observations(id,dedupe_key,source_package,event_type,occurred_at,received_at,acquisition_method) "
        "VALUES('before-v7',?,'com.example.app','notification_posted',10,11,'android_notification_listener')",
        ("d" * 64,),
    )

    apply(connection, 7)
    assert connection.execute(
        "SELECT content_title,content_text,content_hash FROM app_observations WHERE id='before-v7'"
    ).fetchone() == (None, None, None)

    connection.execute(
        "UPDATE app_observations SET content_title=?,content_text=?,content_hash=? WHERE id='before-v7'",
        ("New message", "A real notification excerpt", "e" * 64),
    )
    assert connection.execute(
        "SELECT content_title,content_text,content_hash FROM app_observations WHERE id='before-v7'"
    ).fetchone() == ("New message", "A real notification excerpt", "e" * 64)

    for column, value in [("content_title", "t" * 513), ("content_text", "x" * 7681), ("content_hash", "f" * 63)]:
        try:
            connection.execute(
                f"UPDATE app_observations SET {column}=? WHERE id='before-v7'", (value,)
            )
        except sqlite3.IntegrityError:
            pass
        else:
            raise AssertionError(f"v7 accepted invalid {column} length")


def test_v7_to_v8_accessibility_evidence() -> None:
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys=ON")
    for version in range(1, 8):
        apply(connection, version)

    connection.execute("INSERT INTO sessions VALUES('keep-session','Before UI evidence',100)")
    connection.execute("INSERT INTO notes VALUES('keep-note','keep-session','preserve existing note',101,0)")
    connection.execute("INSERT INTO sources(id,kind,captured_at) VALUES('keep-source','web_page',102)")
    connection.execute("INSERT INTO evidence(id,source_id,excerpt,content_hash,captured_at) VALUES('keep-evidence','keep-source','preserve evidence',NULL,103)")
    connection.execute(
        "INSERT INTO app_observations(id,dedupe_key,source_package,event_type,occurred_at,received_at,acquisition_method,content_title,content_text,content_hash) "
        "VALUES('keep-notification',?,'com.example.app','notification_posted',104,105,'android_notification_listener','Old title','Old body',?)",
        ("a" * 64, "b" * 64),
    )

    apply(connection, 8)
    names = {row[0] for row in connection.execute("SELECT name FROM sqlite_master WHERE type='table'")}
    assert "app_ui_observations" in names
    assert connection.execute("SELECT content_title,content_text,content_hash FROM app_observations WHERE id='keep-notification'").fetchone() == ("Old title","Old body","b" * 64)
    assert connection.execute("SELECT content FROM notes WHERE id='keep-note'").fetchone() == ("preserve existing note",)
    assert connection.execute("SELECT excerpt FROM evidence WHERE id='keep-evidence'").fetchone() == ("preserve evidence",)
    assert connection.execute("SELECT title FROM sessions WHERE id='keep-session'").fetchone() == ("Before UI evidence",)

    row = (
        "ui-1", "c" * 64, "com.example.app", "control_clicked", 200, 201,
        "android_accessibility_service", "MainActivity", "Continue", "android.widget.Button",
        "Checkout screen\\nButton: Continue", "d" * 64, '["password_fields"]', "partial",
    )
    connection.execute(
        "INSERT INTO app_ui_observations(id,dedupe_key,source_package,event_type,occurred_at,received_at,acquisition_method,screen_class,target_label,target_class,content_text,content_hash,redacted_fields_json,snapshot_status) "
        "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)", row
    )
    duplicate = ("ui-2",) + row[1:]
    connection.execute(
        "INSERT OR IGNORE INTO app_ui_observations(id,dedupe_key,source_package,event_type,occurred_at,received_at,acquisition_method,screen_class,target_label,target_class,content_text,content_hash,redacted_fields_json,snapshot_status) "
        "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)", duplicate
    )
    assert connection.execute("SELECT count(*) FROM app_ui_observations").fetchone() == (1,)
    assert connection.execute("SELECT event_type,snapshot_status FROM app_ui_observations").fetchone() == ("control_clicked","partial")

    invalid = (
        ("wrong-source", "e" * 64, "com.example.app", "control_clicked", 1, 2, "android_notification_listener"),
        ("wrong-event", "f" * 64, "com.example.app", "notification_posted", 1, 2, "android_accessibility_service"),
    )
    for values in invalid:
        try:
            connection.execute(
                "INSERT INTO app_ui_observations(id,dedupe_key,source_package,event_type,occurred_at,received_at,acquisition_method) "
                "VALUES(?,?,?,?,?,?,?)", values
            )
        except sqlite3.IntegrityError:
            pass
        else:
            raise AssertionError("UI evidence schema accepted an invalid source/event pairing")

    connection.close()


def test_v8_to_v9_capture_classifications_are_typed_and_append_only() -> None:
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys=ON")
    for version in range(1, 9):
        apply(connection, version)

    connection.execute("INSERT INTO sessions VALUES('keep-session-v9','Preserve me',10)")
    connection.execute("INSERT INTO notes VALUES('keep-note-v9','keep-session-v9','Existing note',11,0)")
    connection.execute("INSERT INTO sources(id,kind,captured_at) VALUES('src-v9','android_share',12)")
    connection.execute(
        "INSERT INTO evidence(id,source_id,excerpt,content_hash,captured_at) VALUES('ev-primary','src-v9','ambiguous shared text',NULL,13)"
    )
    connection.execute(
        "INSERT INTO evidence(id,source_id,excerpt,content_hash,captured_at) VALUES('ev-support','src-v9','supporting excerpt',NULL,14)"
    )

    apply(connection, 9)

    assert connection.execute("SELECT content FROM notes WHERE id='keep-note-v9'").fetchone() == ("Existing note",)
    assert connection.execute("SELECT excerpt FROM evidence WHERE id='ev-primary'").fetchone() == ("ambiguous shared text",)

    unclassified = (
        "class-unclassified", "ev-primary", 1, 1, None, None, None, None,
        "needs_review", "Shared text has no reliable semantic type.", 20,
    )
    connection.execute(
        "INSERT INTO capture_classifications(id,evidence_id,revision,schema_version,target_kind,payload_json,method,confidence_basis_points,review_state,reason,created_at) "
        "VALUES(?,?,?,?,?,?,?,?,?,?,?)", unclassified
    )

    offer_candidate = (
        "class-offer-candidate", "ev-primary", 2, 1, "offer",
        '{"issuer":"Provider","description":"A specific offer","evidence_ids":["ev-primary"]}',
        "model_suggestion", 9200, "needs_review", "Candidate requires explicit user confirmation.", 21,
    )
    connection.execute(
        "INSERT INTO capture_classifications(id,evidence_id,revision,schema_version,target_kind,payload_json,method,confidence_basis_points,review_state,reason,created_at) "
        "VALUES(?,?,?,?,?,?,?,?,?,?,?)", offer_candidate
    )
    connection.execute(
        "INSERT INTO capture_classification_evidence(classification_id,evidence_id,relation_kind) "
        "VALUES('class-offer-candidate','ev-support','supporting')"
    )
    try:
        connection.execute(
            "INSERT INTO capture_classification_evidence(classification_id,evidence_id,relation_kind) "
            "VALUES('class-offer-candidate','ev-primary','supporting')"
        )
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Primary evidence was incorrectly duplicated as a supporting reference")

    assert connection.execute(
        "SELECT review_state,target_kind,method FROM capture_classifications WHERE id='class-unclassified'"
    ).fetchone() == ("needs_review", None, None)
    assert connection.execute(
        "SELECT review_state,target_kind,confidence_basis_points FROM capture_classifications WHERE id='class-offer-candidate'"
    ).fetchone() == ("needs_review", "offer", 9200)

    invalid_rows = [
        # A structured offer cannot become confirmed without an explicit user choice.
        ("bad-structured-offer", "ev-invalid-1", 1, 1, "offer", "{}", "structured_source", 10000, "confirmed", None, 22),
        # A model suggestion cannot self-confirm.
        ("bad-model-confirm", "ev-invalid-2", 1, 1, "note", "{}", "model_suggestion", 9000, "confirmed", None, 23),
        # Unclassified is not a confirmed catch-all.
        ("bad-unclassified", "ev-invalid-3", 1, 1, None, None, None, None, "confirmed", "No type", 24),
        # Explicit user intent must not carry a fabricated confidence score.
        ("bad-user-confidence", "ev-invalid-4", 1, 1, "note", "{}", "explicit_user", 10000, "confirmed", None, 25),
        # Every pending/rejected item must explain why it needs review.
        ("bad-no-reason", "ev-invalid-5", 1, 1, "message", "{}", "structured_source", 9000, "needs_review", None, 26),
    ]
    for index in range(1, 6):
        connection.execute(
            "INSERT INTO evidence(id,source_id,excerpt,content_hash,captured_at) VALUES(?,?,?,?,?)",
            (f"ev-invalid-{index}", "src-v9", f"invalid fixture {index}", None, 30 + index),
        )
    for row in invalid_rows:
        try:
            connection.execute(
                "INSERT INTO capture_classifications(id,evidence_id,revision,schema_version,target_kind,payload_json,method,confidence_basis_points,review_state,reason,created_at) "
                "VALUES(?,?,?,?,?,?,?,?,?,?,?)", row
            )
        except sqlite3.IntegrityError:
            pass
        else:
            raise AssertionError(f"Classification schema accepted invalid row: {row[0]}")

    try:
        connection.execute(
            "INSERT INTO capture_classification_evidence(classification_id,evidence_id,relation_kind) "
            "VALUES('class-offer-candidate','missing-evidence','supporting')"
        )
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Classification evidence accepted a missing evidence record")

    try:
        connection.execute(
            "UPDATE capture_classifications SET review_state='confirmed' WHERE id='class-unclassified'"
        )
    except sqlite3.DatabaseError:
        pass
    else:
        raise AssertionError("Capture classification allowed in-place mutation")

    try:
        connection.execute(
            "UPDATE capture_classification_evidence SET relation_kind='supporting' "
            "WHERE classification_id='class-offer-candidate' AND evidence_id='ev-support'"
        )
    except sqlite3.DatabaseError:
        pass
    else:
        raise AssertionError("Classification evidence link allowed in-place mutation")

    # A correction is a new revision; the original interpretation remains inspectable.
    connection.execute(
        "INSERT INTO capture_classifications(id,evidence_id,revision,schema_version,target_kind,payload_json,method,confidence_basis_points,review_state,reason,created_at) "
        "VALUES('class-correction','ev-primary',3,1,'note','{\"body\":\"A note\"}','explicit_user',NULL,'confirmed',NULL,30)"
    )
    assert connection.execute(
        "SELECT revision,review_state FROM capture_classifications WHERE evidence_id='ev-primary' ORDER BY revision"
    ).fetchall() == [(1, "needs_review"), (2, "needs_review"), (3, "confirmed")]

    try:
        connection.execute(
            "INSERT INTO capture_classifications(id,evidence_id,revision,schema_version,target_kind,payload_json,method,confidence_basis_points,review_state,reason,created_at) "
            "VALUES('revision-gap','ev-primary',5,1,'note','{}','explicit_user',NULL,'confirmed',NULL,31)"
        )
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Classification revision gap was accepted")

    try:
        connection.execute(
            "INSERT INTO capture_classifications(id,evidence_id,revision,schema_version,target_kind,payload_json,method,confidence_basis_points,review_state,reason,created_at) "
            "VALUES('duplicate-revision','ev-primary',3,1,'note','{}','explicit_user',NULL,'confirmed',NULL,32)"
        )
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Duplicate evidence revision was accepted")

    connection.close()


if __name__ == "__main__":
    assert ffi.locco_schema_version() == 9
    assert ffi.locco_migration_statement_count(10) == 0
    test_fresh_install()
    test_populated_v1_upgrade()
    test_v2_to_v3_upgrade_preserves_kernel_data()
    test_v3_to_v4_usage_events()
    test_v4_to_v5_evidence_records()
    test_v5_to_v6_note_order()
    test_v6_to_v7_notification_content()
    test_v7_to_v8_accessibility_evidence()
    test_v8_to_v9_capture_classifications_are_typed_and_append_only()
    print("PASS: Rust ABI migration catalogue through v9; preserved v1-v8 data and added typed append-only classifications.")
