# Locco product recovery plan

**Tracking issue:** https://github.com/ysfclc/Locco/issues/45  
**Baseline:** main at cb28bdcbca35bdc407b7284c3949385b448a4dec (2026-12-06)  
**Product:** existing native Android Locco; no replacement app, package, database or signing lineage.

## Why recovery is necessary

The repository has accumulated substantial engineering capability, but its visible product outcome and verification record have not kept pace. A green build proves that a source revision compiled and its automated checks ran; it does not prove that the user's complete workflow is coherent, that Android permissions behave correctly on the target device, or that the released APK installs and upgrades safely.

The recovery changes the unit of progress from implementation tasks to user journeys with observable postconditions.

## Baseline facts

### Present on main

- Native Home / Library / Activity navigation and a persisted appearance preference.
- Manual and Android share capture for typed Note, Link, Message and bounded text Document flows.
- SQLCipher-backed local storage, Rust-owned migrations through schema v9, source/evidence provenance and append-only classification revisions.
- Review queue, searchable/paginated evidence library, evidence detail and classification history.
- UsageStats lifecycle context, opt-in notification capture, separately consented and allowlisted passive Accessibility observations.
- Local source-health records that distinguish lifecycle, callback receipt and successful persistence.
- Android CI, Rust checks, unit tests, emulator instrumentation, security/policy and protected signing workflows.

These capabilities must be preserved and tested together. They are not evidence that the whole Locco vision is complete.

### Material gaps

- Physical Redmi Note 12 Pro 5G / Android 14 permission, observation, install and in-place-upgrade acceptance is not evidenced by CI.
- The reported universal Offer classification has not been reproduced against an exact installed APK and input; it must not be declared fixed from source inspection alone.
- Full entity identity/relationship/claim history is incomplete.
- Native browser, DOM observation/Stitching, rich Model Hub, local inference runtime and provenance-aware context compiler are not complete.
- Generic capability planning, approval-bound durable execution, cancellation/recovery and postcondition verification are not complete.
- Export/backup/restore and complete deletion/recovery semantics remain incomplete.
- Several product/architecture documents previously carried stale PR, schema and version snapshots. This recovery pass now labels historical baselines and records current-main truth in the key roadmap, product contract, traceability, workspace, UX and typed-capture records; issue-by-issue acceptance status still needs reconciliation.

## Delivery sequence

### Recovery 0 — Establish trustworthy product truth

- Reconcile roadmap, requirement traceability, ADR status and issue dispositions against the current main tree and exact workflow evidence.
- Map each open LOC issue to current code, tests, release artifact and physical-device status.
- Keep IMPLEMENTED, TESTED, DEVICE-VERIFIED and RELEASED as separate states.
- Resolve signing/install diagnostics from exact Android warning text; do not rotate the signer, change package identity, or advise disabling Play Protect to silence an unknown warning.

**Exit:** one accurate baseline and no contradictory project status claims.

### Recovery 1 — Make existing journeys honest and dependable

- Capture → persisted evidence → Review → explicit decision → Library → evidence detail.
- Activity Sources → permission/consent/scope → callback → encrypted persistence → inspectable History.
- Home shows only real pending work and real saved evidence; no empty actions, fake counts or misleading health claims.
- Preserve all current permissions, source adapters, data, settings, IDs, and offline behavior.
- Add regression tests for every corrected state and verify adjacent journeys.

**Exit:** all existing primary journeys pass automated regression checks; remaining physical-device checks are explicitly listed, not implied.

### Recovery 2 — Build the first useful local-intelligence vertical slice

Build a deterministic, on-device context compiler before attaching a model:

1. Select an existing evidence item or user task as the context anchor.
2. Retrieve related local evidence using bounded lexical retrieval and explicit source/time constraints.
3. Produce a typed context pack containing exact evidence IDs, excerpts, timestamps, source provenance, redaction/availability markers and retrieval reasons.
4. Keep source evidence immutable and separate from derived context.
5. Expose the context pack for inspection; no model may silently write classifications or perform actions.
6. Add a replaceable inference interface only after deterministic context and no-model fallback are tested.

**Exit:** a user can inspect why each piece of context was included and open the exact original evidence; no-network mode works; bounded memory/latency is measured on the target device.

### Recovery 3 — Connect the knowledge layer

- Add stable entity identity, explicit relationships, source-backed claims and contradiction/supersession history.
- Build links only from validated user decisions, structured source facts or reviewable proposals.
- Keep every relationship navigable to its source evidence.
- Do not turn observation metadata into semantic entities.

**Exit:** entity/relationship integrity and provenance survive restart, migration, correction and export/restore.

### Recovery 4 — Add the real browser and source ecosystem

- Native browser with normal user browsing, account sessions, tabs, history, downloads and privacy controls.
- Origin/frame-attributed DOM observation with bounded schemas, sensitive-field filtering and fresh locator validation.
- Model catalogue with artifact digest, source, license and runtime compatibility.
- Source adapters remain capability-based and honest about Android/provider limits.

**Exit:** browser and source flows work without AI; AI-enhanced observation remains optional and cannot bypass sandbox/security boundaries.

### Recovery 5 — Controlled capabilities and actions

- Generic task-to-capability planning, not hardcoded vertical workflows.
- Typed plans, explicit approval bound to the exact payload, cancellation, idempotency, durable recovery and uncertain-side-effect handling.
- Prefer documented APIs, intents and App Links; use narrowly scoped UI interaction only with explicit user authorization.
- Verify postconditions from fresh source evidence; never equate a click with success.

**Exit:** end-to-end unfamiliar-task fixtures pass, including denial, cancellation, process death, duplicate delivery and uncertain outcomes.

## Release and verification rules

For every candidate:

- Record exact source SHA, package, versionCode/versionName, signer fingerprint and APK SHA-256.
- Run Rust formatting/tests/Clippy/migration checks; Android build/unit/instrumentation; security/policy and governance.
- Inspect manifest, ABI payloads and signature with Android build-tools.
- Test in-place upgrade with representative data when the install path changes. Never require uninstall/clear-data as a routine fix.
- Capture emulator screenshots for changed UI states. Record physical-device checks separately.
- A failed, skipped or unavailable check remains FAIL, NOT RUN or BLOCKED; it is never silently counted as PASS.
- Do not close a LOC issue until its own acceptance criteria are met and the relevant artifact is identified.

## First implemented correction

Recovery 1 begins by removing the Home Review card when the persisted review queue is empty. The card now appears only when there is actual pending work; singular and overflow copy are explicit and covered by unit tests. This is intentionally a small first correction, not a claim that the broader workspace redesign is complete.
