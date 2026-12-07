# ADR-0016: Persist typed capture interpretations as append-only revisions

**Status:** Implemented on main; schema-v9 typed capture persistence and the Compose capture/review integration are present in the current application. Physical-device acceptance and independent security review remain separate gates.  
**Date:** 2026-12-05  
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
8. The evidence/revision pair is unique, and a database trigger requires each new revision to be exactly the next revision for that evidence item.

### capture_classification_evidence

Supporting evidence references are stored as explicit foreign-key rows. The primary evidence is stored on the classification itself and cannot be duplicated as a supporting reference. Missing evidence is rejected.

### History and correction

Classification rows and supporting evidence links reject in-place updates. A correction is inserted as the next revision; earlier interpretations remain inspectable. Explicit user deletion remains possible through the product's deletion path. No migration backfills or relabels existing records.

## Validation and persistence boundaries

- PR #29 exposes a bounded JNI/FFI validation API that constructs and validates the corresponding typed Rust payload. Individual strings are capped at 65,536 UTF-8 bytes, field arrays at 40 entries, and aggregate payload fields at 131,072 bytes.
- PR #30 adds typed Kotlin payload models and an SQLCipher write/read adapter. It validates with Rust before writes, persists source/evidence/classification/supporting evidence atomically, appends revisions instead of overwriting, and revalidates stored payloads before returning them.
- Compose must call the adapter and must never write directly to schema v9.
- Neither PR introduces an automatic classifier or a user-facing correction/review experience.
- Existing Compose capture/share callers are not yet wired to this adapter; the legacy note-only path remains active until that integration lands.

## Migration and compatibility

- v8 remains unchanged and is upgraded additively to v9.
- Existing sessions, notes, sources, evidence and observations are preserved.
- The application ID, signing identity, database key and encrypted database are unchanged.
- No reset, destructive rewrite, downgrade or automatic relabelling is permitted.
- Any future rollback after v9 ships must preserve schema and user-created classification history.

## Verification required

- [x] Rust migration catalogue and SQLite harness execute the exact v9 statements.
- [x] Fresh-install schema includes both tables, indexes and triggers.
- [x] Populated v8→v9 migration preserves existing records in automated tests.
- [x] SQL constraints reject invalid state/method/target combinations, missing evidence and duplicate/out-of-order revisions.
- [x] Corrections append revisions without overwriting prior interpretations in automated tests.
- [x] Android SQLCipher instrumentation verifies encrypted persistence across reopen and populated v8→v9 upgrade.
- [ ] Independent code/security review.
- [x] PR #32 connects the Compose capture/share path to explicit Note, Link and Unclassified intents and adds a provenance-backed Review tab with append-only Note/Link decisions; exact-head CI and independent review remain separate gates.
- [ ] Broader Home/Library/Activity workspace redesign and full visual/accessibility audit.
- [ ] Physical Redmi upgrade and real capture behavior.

## Known gaps

- No automatic semantic classifier is connected.
- PR #32 connects the existing Compose capture/share caller to typed persistence. Shared text defaults to Unclassified; Note and Link require explicit user intent.
- PR #32 adds a Review tab with evidence/source provenance and append-only explicit Note/Link decisions. Other semantic types still need dedicated validated UI before exposure.
- No automatic semantic classifier, Offer capture UI or model authority is included.
- The broader native workspace redesign and full visual/accessibility audit remain pending.
- The exact APK/version/SHA showing the reported universal-offer behavior remains unknown.
- The reported behavior is not yet reproduced or proven fixed.
- Physical-device verification and independent review remain pending.

## Current-main status — 2026-12-07

The historical PR references above record how the decision was implemented. Current main (baseline cb28bdcbca35bdc407b7284c3949385b448a4dec) contains the v9 migration, Rust validation boundary, typed Kotlin persistence adapter, Compose typed capture path, evidence-backed Review route, append-only user corrections and semantic status in Home/Library. The exact current source is not an unmerged PR stack.

The reported universal-Offer behavior is still not verified against the exact installed APK and input. This ADR's database constraints and source audit are not a substitute for reproducing that report on the affected build. Physical Redmi capture/upgrade acceptance and independent security review remain NOT RUN.
