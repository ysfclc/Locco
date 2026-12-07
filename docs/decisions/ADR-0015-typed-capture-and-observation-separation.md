# ADR-0015: Separate capture provenance, observations and semantic classification

**Status:** Accepted for the V1 capture contract; persistence and UI integration remain pending  
**Date:** 2026-12-04  
**Owners:** Product + Rust Kernel + Android  
**Related:** LOC-0025, LOC-0015, ADR-0004, ADR-0014

## Context

The user reported that captured material is being treated as an offer regardless of its actual meaning. The current main-branch Android source was traced from Android share intent through parsing, capture preparation, encrypted persistence and rendering. That path does not contain an offer classifier: shared text is stored as a note with source kind shared_text; notification, accessibility and usage adapters store observation signals. The reported behavior is therefore not reproduced by the inspected main source and may belong to a different installed build or a downstream layer not present in the current repository.

The existing architecture already requires immutable evidence before interpretation (ADR-0004), and the product contract requires observed events, source facts, deterministic extraction, user actions, AI interpretations and external outcomes to remain distinct.

A previous UX proposal grouped notes, links, messages, notifications, screen observations, app activity and unclassified into one list of entity types. That grouping is rejected as semantically incorrect: several are observation kinds, and unclassified is a review state.

## Decision

### 1. Keep four namespaces distinct

| Namespace | Meaning | Examples | Must not be confused with |
|---|---|---|---|
| Acquisition | How material entered Locco | manual text, Android share, notification listener, Accessibility, UsageEvents, file import, browser capture | semantic content type |
| Evidence | Immutable material and provenance | bounded text, selected DOM, content hash, source ID, event/receive time, redactions | interpretation |
| Observation | A source signal/event that an adapter actually saw | notification received, screen changed, accessible control clicked, app foregrounded | domain entity or user intent |
| Interpretation | A versioned proposal or confirmed meaning derived from evidence | note, link, message, offer, task, transaction, person, place | original evidence |

### 2. V1 closed type namespaces

**Content artifacts**
- note
- link
- message
- document

Each artifact has its own payload schema and validators. A generic text blob is not a valid substitute for all four.

**Domain entities**
- person
- organization
- place
- object
- product
- offer
- task
- transaction
- event

These are stable, connectable domain objects. They require a registered, versioned schema and evidence references. They are not created merely because a notification or screen was observed. The legacy Rust EntityRecord still exposes a free-form kind string, but code search found no production call site outside its own tests; it is a compatibility scaffold, not an approved path for new writes. New domain-entity writes must use a validated typed payload and schema registration rather than that free-form field.

**Observation kinds**
- notification_received
- screen_state_changed
- control_clicked
- container_scrolled
- app_foregrounded
- app_backgrounded

These describe what the source adapter observed. They are not user-facing domain entity types.

**Review state**
- needs_review
- confirmed
- rejected

Unclassified is represented as a classification with no target and state needs_review, plus a human-readable reason. It is not a catch-all entity kind and cannot be silently promoted.

### 3. Classification envelope

Every interpretation candidate is linked to immutable evidence and records:
- schema version;
- optional typed target (one artifact kind or one domain entity kind);
- classification method: explicit_user, deterministic_rule, structured_source, or model_suggestion;
- optional confidence in integer basis points from 0 to 10,000;
- review state;
- human-readable reason when review or rejection is required.

Invariants:
1. A confirmed/rejected classification has exactly one typed target and a derivation method.
2. An unclassified item has no target and no derivation method.
3. Explicit user choices do not carry a fabricated model confidence score.
4. Deterministic rules, structured-source extractors and model suggestions record confidence.
5. A model suggestion cannot be stored as confirmed without a separate user confirmation that creates a new explicit-user interpretation.
6. Rejected and review-needed candidates retain a reason.
7. Corrections create a new interpretation revision; they never overwrite evidence.
8. Multiple interpretations may reference the same evidence; one source can produce several observations and entities.

### 4. Safe V1 capture behavior

| Input | V1 behavior |
|---|---|
| User opens the explicit note composer | Create a note because the user chose that task |
| Android shares a URL-only payload | Offer a link candidate; validate the URL and preserve the original shared text |
| Android shares arbitrary text | needs_review until the user chooses a valid artifact/entity type |
| Android notification | Store a notification_received observation and any separately consented content evidence; do not infer an offer |
| Accessibility screen/control signal | Store the exact observation kind and completeness; do not infer a domain entity |
| UsageStats transition | Store contextual app-activity observation only |
| Promotional or offer-like words in text | No offer inference from wording alone |
| Structured provider adapter with a versioned offer schema | May propose an offer; model/rule candidates remain reviewable until policy and evidence requirements are met |
| User explicitly confirms an offer | Create an offer interpretation only after its registered offer schema validates |

Transport metadata (shared_text, Android notification category, package name, event type) never acts as a semantic discriminator.

### 5. Offer is a real type, not a default

The canonical product contract includes offers as a domain object. This ADR does not remove that capability. It prevents universal offer coercion.

An offer schema must require:
- a non-empty issuer/source identity;
- a non-empty offer description;
- at least one immutable evidence reference;
- the versioned generic offer schema (V1); source-specific subtype schemas are separate future extensions;
- optional value represented as integer minor units plus a three-letter uppercase currency code (never an unlabelled float); current validation checks code syntax, not full ISO-4217 membership or currency-specific minor-unit metadata;
- optional validity interval with start <= end;
- optional terms and source-specific typed fields.

A ride offer must not be considered complete when its source exposes important facts such as amount, pickup and destination but the extractor silently drops them. The current generic schema does not yet include ride-specific pickup/destination fields or source-specific subtypes. Source-specific extensions must declare their fields, validators, required/optional status and provenance before they can be used. Until the relevant schema is registered and validated, the candidate remains needs_review.

### 6. Source truth and user trust

- Original evidence is immutable and retrievable.
- Source facts, extracted fields, model suggestions, user corrections and verified outcomes are shown as separate layers.
- Missing, redacted, truncated, partial and unavailable fields remain explicit.
- No confidence score is presented as calibrated probability unless calibration is measured.
- A model cannot grant authority, write a confirmed entity directly, or certify its own success.
- Notification content remains governed by the existing separate consent and minimization rules.

## Implementation boundary in this change

The Rust kernel adds validated note, link, message and document payloads; a minimal versioned offer payload; and the typed classification envelope with unit tests for their invariants. This is a domain contract only. It is not yet wired to Android capture, SQL persistence, FFI, the review queue or the UI. No claim is made that the installed-app offer behavior is fixed by this change.

The current Android schema is version 8. Any persistence implementation requires a new Rust-owned additive migration, migration tests against populated encrypted v8 data, and an in-place upgrade test. The generic offer currency validator currently checks only three uppercase ASCII letters; full ISO-4217 membership and currency minor-unit metadata require a versioned registry. No reset, destructive rewrite or silent relabeling is permitted.

## Verification and release gates

- Rust tests prove that unclassified has no target, explicit user selection has one target, model suggestions remain pending, invalid confidence is rejected, and observation kinds cannot be passed as entity kinds.
- Integration tests must cover manual note, URL share, arbitrary shared text, message, notification, screen observation, app activity, offer-like promotional text, structured offer evidence and ambiguous content.
- Persisted classifications must round-trip exactly and retain source/evidence references after restart and upgrade.
- Offer false-positive and false-negative review must use a labelled mixed corpus. Thresholds must be agreed before enabling automatic source-specific proposals.
- Android UI must expose review and correction without losing the original evidence.
- Build, migration, accessibility, visual and physical-device gates remain separate; passing Rust tests does not close them.

## Known unknown

The exact APK/version/SHA and screen on which the user observed universal offer classification have not been identified. Current main source does not reproduce the behavior. That discrepancy remains open under LOC-0025 and must be reconciled before declaring the reported defect fixed.

## Current-main implementation update — 2026-12-07

The implementation-boundary text above describes the original ADR change, not the current repository state. Main now contains the schema-v9 append-only classification persistence, bounded Rust/JNI validation, typed Kotlin adapter, Compose capture/share integration, evidence-backed Review flow and append-only explicit-user Note/Link corrections. Shared arbitrary text is kept Unclassified / needs-review unless the user chooses a type.

The reported universal-Offer behavior is still not reproduced against the exact installed APK and input. The typed schema and current source audit are not proof that the user's observed behavior has been fixed. LOC-0025 remains open until the affected build and capture path are identified and tested. Physical-device behavior and independent security review remain separate acceptance gates.
