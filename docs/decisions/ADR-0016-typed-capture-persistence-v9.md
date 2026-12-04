# ADR-0016: Persist typed capture interpretations as append-only revisions

**Status:** Implemented in draft PR #28; pending independent review  
**Date:** 2026-12-04  
**Owners:** Product + Rust Kernel + Android  
**Related:** LOC-0025, ADR-0004, ADR-0012, ADR-0015

## Context

ADR-0015 defines typed artifact/offer payloads and a classification envelope that separates source acquisition, immutable evidence, observations and semantic interpretation. The existing encrypted schema v8 stores source/evidence and Android observations, but has no durable representation for classification proposals, user confirmations or corrections.

A semantic type must never overwrite source evidence. A correction must preserve the previous interpretation. Ambiguous content must remain explicitly unclassified and reviewable rather than being silently coerced into a convenient type.

## Decision

Schema v9 adds two append-only classification tables to the existing Rust-owned migration catalogue.

### capture_classifications

Each row records one interpretation revision:

- stable classification ID;
- primary immutable evidence ID (foreign key to `evidence`);
- monotonically increasing revision number per evidence item;
- classification schema version;
- optional closed target discriminator: `note`, `link`, `message`, `document`, or `offer`;
- optional type-specific payload JSON, bounded to 64 KiB;
- optional derivation method: `explicit_user`, `deterministic_rule`, `structured_source`, or `model_suggestion`;
- optional confidence in integer basis points (0–10,000);
- review state: `needs_review`, `confirmed`, or `rejected`;
- mandatory reason for unclassified, review-needed or rejected records;
- creation timestamp.

Database constraints enforce envelope invariants:

1. Unclassified means no target, no payload, no method, no confidence, and state `needs_review` with a reason.
2. A typed target requires a payload and derivation method.
3. Explicit user choices carry no inferred confidence score.
4. Deterministic, structured-source and model proposals carry bounded confidence.
5. Model suggestions cannot self-confirm.
6. Offers cannot become confirmed through a deterministic, structured-source or model method; explicit user confirmation is required.
7. Review-needed and rejected interpretations require a reason.
8. The evidence/revision pair is unique.

### capture_classification_evidence

Supporting evidence references are stored as explicit foreign-key rows. The primary evidence is stored on the classification itself and cannot be duplicated as a supporting reference. Missing evidence is rejected.

### History and correction

Classification rows and supporting evidence links reject in-place updates. A correction is inserted as the next revision; earlier interpretations remain inspectable. Explicit user deletion remains possible through the product's deletion path. No migration backfills or relabels existing records.

## Validation boundary

SQL enforces envelope and referential invariants, not the inner semantics of `payload_json`. The typed Rust constructors in ADR-0015 remain the domain validator. PR #29 adds a bounded JNI/FFI validation API that constructs and validates the corresponding typed Rust payload. Kotlin must not become a second source of semantic truth.

PR #30 adds typed Kotlin payload models and an atomic SQLCipher read/write adapter. The adapter validates with Rust before writes, persists classification plus supporting evidence in one transaction, appends revisions instead of overwriting, and revalidates stored payloads before returning them. The capture/review UI is still pending; Compose must call the adapter and must never write directly to schema v9. This does not by itself fix the user's installed-app classification behavior.

## Migration and compatibility

- v8 remains unchanged and is upgraded additively to v9.
- Existing sessions, notes, sources, evidence and observations are preserved.
- The application ID, signing identity, database key and encrypted database are unchanged.
- No reset, destructive rewrite, downgrade or automatic relabelling is permitted.
- Any future rollback after v9 ships must preserve schema and user-created classification history.

## Verification required

- Rust migration catalogue and SQLite harness execute the exact v9 statements.
- Fresh-install schema includes both tables, indexes and triggers.
- Populated v8→v9 migration preserves existing records.
- SQL constraints reject invalid state/method/target combinations, missing evidence and duplicate revisions.
- Corrections append revisions without overwriting prior interpretations.
- Android SQLCipher instrumentation verifies encrypted persistence across reopen and populated v8→v9 upgrade.
- Physical Redmi upgrade and real capture behavior remain separate device acceptance gates.

## Known gaps

- No Kotlin classification read/write adapter is included in this migration.
- No JNI/FFI payload validator is included yet.
- No capture UI, correction UI or review queue is wired.
- The exact APK/version/SHA showing the reported universal-offer behavior remains unknown.
- The schema's payload JSON must not be written until Rust validation is available.
