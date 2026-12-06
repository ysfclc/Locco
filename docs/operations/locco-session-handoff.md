# Locco — durable session handoff and execution queue

**Document status:** working handoff; update this file whenever a milestone, branch, PR, verification result or blocker changes.  
**Last reconciled:** 2026-12-06  
**Canonical product definition:** [locco-product-contract.md](../product/locco-product-contract.md)  
**Roadmap:** [roadmap.md](../product/roadmap.md)  
**Feedback register:** [feedback-register.md](../product/feedback-register.md)

This file is the continuity anchor for every future Locco engineering session. It is an execution record, not a replacement for the product contract, architecture decisions, GitHub issues or PR evidence.

## 1. Non-negotiable operating rules

1. Continue the existing `ysfclc/Locco` application. Do not create a replacement app, parallel scaffold, package ID, database or product identity.
2. Before changing code, re-read this handoff, the canonical product contract, current roadmap, relevant ADRs, linked issues and the exact current branch/PR heads. This document is a snapshot and can become stale.
3. Treat repository state and source code as evidence. Never infer implementation from a PR title, issue status, green build, old chat or stale SHA.
4. Work one coherent milestone at a time. Make the smallest end-to-end increment that improves the actual product.
5. Preserve raw evidence, provenance, existing records, application identity, signing lineage and upgrade paths. No destructive reinstall, database reset or silent relabeling.
6. Keep acquisition provenance, raw evidence, observation, deterministic extraction, user action and model interpretation distinct.
7. Unknown or ambiguous data stays explicitly unknown/review-needed. Never force a semantic type, use `offer` as a default, or allow a model to confirm its own suggestion.
8. A UI label is not a data fix. Trace the full path from acquisition to persistence, interpretation, query/projection and rendering.
9. Do not claim a bug is fixed until a regression reproduces the reported failure and proves the corrected end-to-end behavior, including persistence/restart.
10. Do not claim physical-device, release, signing or independent-review acceptance unless the exact evidence exists.
11. Keep PRs unmerged until the required independent review and all exact-head checks pass. Draft status is intentional while acceptance work remains.
12. Never weaken or delete an existing test to make a workflow green. Record failures and explain the actual root cause.
13. Prefer local/offline and zero-mandatory-cost operation. Do not introduce paid APIs, hosted services or new dependencies without a justified decision.
14. Future sessions must update this file with exact SHAs, checks, links, decisions, open risks and the next executable task before stopping.

## 2. Product truth to preserve

Locco is one evolving, mobile-first, local-first, Rust-cored personal intelligence and action environment. Its value is inspectable, evidence-backed facts, objects, events, actions and changes—not generic app-open counters or a CRM dashboard.

The core loop is:

**Acquire → Preserve → Understand → Connect → Reason → Decide → Act → Verify → Learn.**

Every displayed claim must be traceable to original evidence and its acquisition method. Interpretation is separate from evidence. Missing or inaccessible content is shown as unavailable/partial/inferred, never fabricated. The user remains the authority; side effects require explicit policy checks, approval and verification.

The product contract is authoritative for the wider vision. This queue deliberately prioritizes the two immediate user-reported failures—unreliable capture semantics and an uninviting/confusing native UX—before expanding into broader capabilities.

## 3. Verified repository snapshot — 2026-12-04

### Main

- Default branch: `main`
- Exact main head observed: `3a2f06d0e5a5bf1178a396af0886a827dbd626e3`
- Application ID in the current product baseline: `com.locco.app`
- The local `/testbed` directory was not available in the execution environment during this reconciliation. No local build/test command is claimed here.
- GitHub branch metadata reported `main` as **not protected** and required status checks as disabled. This is a repository-settings governance gap; a document or CI workflow alone does not enforce branch protection.

### Open draft PRs

| PR | Branch → base | Exact head observed | Current scope | State |
|---|---|---|---|---|
| [#26](https://github.com/ysfclc/Locco/pull/26) | `product/locco-home-capture-ux` → `main` | `001d414dde3a965159fb86a937fa356a047bc8fc` | Design tokens + UX/capture blueprint; no screen redesign | Open, draft, unmerged |
| [#27](https://github.com/ysfclc/Locco/pull/27) | `fix/locco-capture-semantics-v1` → `main` | `63e072e3d2ffa5a9c826d9111b2a7ec2d0f43370` | Typed capture semantics and review invariants; includes primary-evidence referential-integrity validation | Open, draft, unmerged |
| [#28](https://github.com/ysfclc/Locco/pull/28) | `feature/locco-capture-persistence-v1` → `fix/locco-capture-semantics-v1` | `4606be837bc0e90c6f63e8db69ef6514baf8ba54` | Rust-owned schema v9 typed classification persistence; contiguous revision enforcement and migration coverage | Open, draft, unmerged |
| [#29](https://github.com/ysfclc/Locco/pull/29) | `feature/locco-capture-validation-ffi-v2` → `feature/locco-capture-persistence-v1` | `9c28b68f97c51069c8b6e9ce8bfed97b5de866fd` | Rust typed payload validator exposed through JNI + bounded-input validation | Open, draft, unmerged |
| [#30](https://github.com/ysfclc/Locco/pull/30) | `feature/locco-capture-persistence-api` → `feature/locco-capture-validation-ffi-v2` | `a5d19240dd0bba93bfac70b96c73fe2967ea5e58` | Kotlin typed payload model + atomic SQLCipher persistence/history/review-queue API | Open, draft, unmerged |

PR #28 is stacked on PR #27. Do not retarget, rebase, merge or close either one without re-reading their exact current state and preserving that dependency. PR #26 is independent and based on main.

### Exact-head CI evidence for PR #28

For prior head `7150b97e5ba4ceffb256d16207536749b004a1cc`, the GitHub Actions workflow-run listing returned these completed successful runs:

- Change governance — run `47330132394`
- Security and policy checks — run `47329243540`
- Android debug APK — run `47329243556`
- Change governance — run `47329243669`
- Rust core checks — run `47329243821`

The PR had no submitted reviews and no requested reviewers at the time checked. A follow-up audit found that the UNIQUE(evidence_id, revision) constraint prevented duplicates but did not enforce contiguous next revisions. PR #28 now adds a BEFORE INSERT trigger and a regression test rejecting gaps/out-of-order revisions. The new exact head is `4606be837bc0e90c6f63e8db69ef6514baf8ba54`; its Rust, Android, security and governance workflows were still running at last check (governance passed). Re-check all exact-head runs. This is CI evidence, not independent review or product/device acceptance.

### What these PRs do not yet prove

- PR #27's typed domain contract is not yet wired through the Android capture path, SQLCipher repository API or user-facing review UI.
- PR #28 adds persistence schema and migration tests. PR #29 adds Rust validation through JNI. PR #30 adds typed Kotlin payload models and an atomic SQLCipher persistence/read/history/review-queue API. These remain draft stacked PRs and are not yet merged or wired into the existing Compose capture UI.
- PR #26 defines a token/blueprint foundation; it does not redesign the app screens or prove visual quality/accessibility on a device.
- The reported “everything becomes an offer” behavior has not been reproduced against a known installed APK and has no confirmed root cause.
- No physical Redmi Note 12 Pro 5G verification is recorded for this work.
- No PR #26/#27/#28 has been merged.

## 4. Canonical feedback and tracking

- [LOC-0024 / #24 — native workspace UX recovery](https://github.com/ysfclc/Locco/issues/24): current screens, routes, states and flows must be audited before a coherent native redesign. Keep the user’s rejection of the CRM-like experience as the acceptance driver.
- [LOC-0025 / #25 — incorrect universal “offer” classification](https://github.com/ysfclc/Locco/issues/25): root cause remains unverified. Trace every source and projection; preserve original evidence; add a mixed-corpus regression suite.
- [LOC-0004 / #7 — first usable core vertical slice](https://github.com/ysfclc/Locco/issues/7): broader persistence/workspace acceptance remains open.
- [LOC-0015 / #15 — evidence-backed cross-app activity and action environment](https://github.com/ysfclc/Locco/issues/15): broader event inspector and cross-app product contract remains open.

Do not close these issues because a schema, blueprint, mockup or green build exists. Update them only with exact implementation and acceptance evidence.

## 5. Ordered execution queue

The order below is intentional. Reconcile current repo state before starting each item. Do not start a later milestone merely because an earlier PR is green.

### P0 — Reconcile and harden the typed-capture PR stack

**Tracking:** #25, PRs #27 and #28  
**Owner:** future Locco engineering session

Tasks:
- Re-fetch PR #27/#28 metadata, changed files, commits, review threads and exact-head workflow runs.
- Inspect the Rust semantic model, validation rules, migration v9 DDL, triggers, foreign keys, FFI contract tests and Android encrypted-upgrade test—not just PR descriptions.
- Check append-only semantics, revision ordering, duplicate handling, primary/supporting evidence integrity, timestamp behavior, malformed/oversized input, error propagation and transaction boundaries. ADR-0016 explicitly permits user-requested deletion; cascading deletion is therefore not automatically a defect, but deletion/retention UX and source/evidence cascade semantics must remain explicit and tested.
- Confirm schema version progression from v8 to v9 and behavior on fresh databases, populated v8 databases, interrupted migrations and reopen.
- Review whether the persistence model can represent correction/rejection without mutating historical evidence or allowing ambiguous records to become confirmed.
- Record any defect as a focused fix with a regression test. Do not rewrite the stack wholesale.

**Exit gate:** code-level review complete; exact-head CI green; independent review obtained; PR dependency/merge sequence documented. No merge before reviewer approval and repository governance checks.

### P1 — Review and reconcile the existing Rust FFI + Kotlin persistence stack

**Tracking:** #25, PRs #29 and #30  
**Dependency:** P0 schema v9 accepted

The implementation is already present in draft PRs; do not duplicate it. PR #29 adds a bounded Rust validator through JNI and Android instrumentation. PR #30 adds Kotlin typed payloads, strict JSON decoding, Rust revalidation on writes and reads, atomic source/evidence/classification/supporting-link transactions, append-only revision allocation, latest/history/review-queue queries and SQLCipher instrumentation.

Tasks:
- Re-fetch and inspect PR #29/#30 exact heads, diffs, review threads and CI. Neither had independent reviews at the last reconciliation.
- Inspect the JNI field-order contract, null/error fail-closed behavior, payload type/range validation, Kotlin JSON codec, and exact same-object validation→serialization guarantee.
- Inspect transaction rollback on missing supporting evidence, revision allocation under concurrent writers, latest/history/review query ordering, and read-time Rust revalidation.
- Reconcile the stack after PR #28's new head `4606be837bc0e90c6f63e8db69ef6514baf8ba54`: PR #29's base branch now points to the new PR #28 head, but PR metadata still showed the old base SHA `7150b97e5ba4ceffb256d16207536749b004a1cc`. Verify merge-base/diff and rebase/re-run checks if needed. PR #30 depends on PR #29.
- Keep Rust authoritative. Kotlin must not write around validation or persist a payload different from the one validated.
- Keep existing v8 records untouched; no retroactive auto-classification.

**Exit gate:** PR #28→#29→#30 dependency chain is coherent at current heads; all exact-head checks pass; independent review obtained; atomicity, revalidation and revision invariants are verified. No merge before review and governance gates.

### P2 — Wire the existing capture UI and real Android sources to typed persistence

**Tracking:** #25, #24  
**Dependency:** P0/P1 stack reviewed and accepted

Tasks:
- Trace every acquisition adapter and every downstream consumer: share intents, manual capture, notifications, Accessibility observations, UsageStats context, search/indexing, timeline/library cards, detail screens and any model/prompt pipeline.
- Search all active branches and relevant history for `offer`, defaults, enum conversions, parser fallbacks, prompt instructions, adapters, serializers and UI projections.
- Identify exactly where the user sees the “offer” label. Do not assume it originates in the adapters already inspected.
- Keep source kind/provenance separate from semantic type. A shared-text transport is not a semantic type; Android notification category is not a domain entity.
- Establish a deliberately small, evidence-backed V1 semantic vocabulary. The UX blueprint's `note/link/message/notification/screen_observation/app_activity_signal/unclassified` list is a **proposal**, not an approved exhaustive taxonomy. Do not silently expand it into a large CRM/entity taxonomy.
- Keep actual domain objects such as an offer distinct from source/observation kinds. An offer may only be asserted when its required evidence exists; otherwise remain unclassified/review-needed.
- Connect deterministic extraction and model suggestions to the typed contract. Model output is a suggestion with provenance/confidence, never authority.
- Preserve the exact raw payload, hash, source locator, timestamps, redaction/coverage metadata and original classification history.

**Exit gate:** each capture source has a documented mapping; no universal/default offer path remains; unknown stays unknown; evidence can be inspected; regression corpus proves unrelated content is not misclassified.

### P3 — Mixed-corpus and end-to-end capture acceptance

**Tracking:** #25  
**Dependency:** P2 connected

Tasks:
- Build a versioned, privacy-safe test corpus covering ordinary messages, notifications, links, notes, screen observations, reminders, appointments, documents, receipts, transactions, promotional content, real offers and ambiguous samples.
- Include multilingual, empty, malformed, truncated, duplicate, delayed, edited and low-confidence inputs.
- Assert raw evidence and provenance remain unchanged; assert deterministic fields and semantic interpretation separately.
- Measure per-class precision/recall and especially false-positive offer classification. Agree thresholds before release; do not choose thresholds after seeing results.
- Test correction, rejection, re-review, revision history, duplicate capture, process death, restart and database upgrade.
- Reproduce the reported user-visible failure against the matching installed APK/source SHA if the user can provide it; otherwise state exactly what source-level reproduction is and is not possible.

**Exit gate:** the original failure is reproduced and fixed, or the remaining inability to reproduce is precisely documented; all regression cases pass; exact capture-to-inspector behavior is verified.

### P4 — Implement the native workspace redesign

**Tracking:** #24, PR #26 blueprint  
**Dependency:** semantic model and real capture flow stable enough to design around

Tasks:
- Audit all current screens, navigation, state owners, actions, permission flows, loading/empty/error/offline states and capture pathways at the exact implementation SHA.
- Evaluate the blueprint's proposed Home/Library/Activity IA against the actual product contract and current capabilities. Treat it as a design proposal, not a user-approved final IA.
- Produce a complete native Compose information architecture and interaction specification before screen implementation.
- Use the semantic token system consistently; migrate components end-to-end rather than leaving unused tokens.
- Design around real user information and actions—not debug metadata, database concepts, permission toggles or generic CRM cards.
- Provide meaningful event/evidence inspectors, clear capture feedback, a review queue for uncertain classifications and honest source-health states.
- Preserve current capture, timeline, sessions and observer capabilities during migration.
- Include responsive layouts, dark/light themes, dynamic type, TalkBack, keyboard/focus behavior, contrast, minimum 48dp touch targets and polished empty/loading/error/permission states.
- Capture emulator screenshots for primary/secondary states and inspect them critically. Revise any screen that still feels like a generic dashboard or admin panel.

**Exit gate:** coherent native experience implemented in the existing app; real flows work; visual and accessibility evidence exists at exact SHA; existing capabilities and data are preserved.

### P5 — Release and physical-device acceptance

**Tracking:** #24, #25, #7, #15 and release process  
**Dependency:** P3 and P4

Tasks:
- Verify all required Rust, Android, security/policy and governance checks on the exact candidate SHA.
- Obtain independent code/security/product review as required by repository governance.
- Verify package ID, versionCode/versionName, signing certificate continuity, APK digest and native library payload.
- Install as an in-place update over the existing Locco app on the Redmi Note 12 Pro 5G (Android 14 / API 34); do not clear app data.
- Verify launcher icon, launch, capture, notification and Accessibility opt-in/revocation, selected-app scope, inspector, classification review/correction, process restart, encrypted persistence and upgrade behavior.
- Record battery/thermal and OEM-specific behavior where relevant.
- Separate automated emulator evidence, signed artifact evidence and physical-device evidence. Mark anything not actually run as NOT RUN.
- Publish only after all required gates pass. Keep unresolved issues open.

**Exit gate:** signed, identity-preserving release candidate with exact provenance and successful in-place physical-device acceptance.

## 6. Session start protocol — execute every time

At the beginning of every new Locco session:

1. Open this file and the canonical product contract/roadmap.
2. Fetch current `main` SHA and all open Locco PRs/issues relevant to this queue.
3. Re-fetch exact PR heads, base branches, draft/merge state, reviewers, review threads and workflow runs. Never rely on the snapshot above without revalidation.
4. Check whether `/testbed` exists and whether the required Rust/Android toolchains are available. If absent, use available GitHub CI evidence and mark local verification NOT RUN.
5. Identify the single highest-priority incomplete task and its dependencies.
6. Read all relevant source files and tests before editing.
7. State the task's expected outcome and failure modes internally, then implement the smallest complete slice.
8. Run the narrowest relevant tests first, then the full required checks. Inspect failures rather than masking them.
9. Review the diff for data loss, compatibility, security, accessibility, UX coherence and accidental scope creep.
10. Update the linked GitHub issue/PR and this handoff with exact SHA, checks, outcomes, remaining risks and the next task.
11. Leave work unmerged if independent review or required acceptance is missing.

### Session completion note template

Append a dated entry below whenever meaningful work is performed:

- **Date:**
- **Task / issue / PR:**
- **Base SHA → resulting SHA:**
- **Files changed:**
- **Behavior implemented:**
- **Tests actually run and results:**
- **CI workflow/run IDs on exact SHA:**
- **Independent review:**
- **Device/release verification:**
- **Data/migration/security impact:**
- **Known gaps / NOT RUN:**
- **Next single task:**

## 7. Current next action

Continue **P0: inspect PR #27 and PR #28 source-level correctness at their current exact heads**, with particular attention to schema v9 migration/append-only invariants, contiguous revision enforcement, and the typed primary-evidence relationship. Then proceed to P1 only after P0's contract is stable. Do not start the UI implementation or claim the offer bug fixed merely because the PR checks pass.

---

## Session log

### 2026-12-04 — handoff established

- Reconciled main at `3a2f06d0e5a5bf1178a396af0886a827dbd626e3`.
- Reconciled PR #26 head `001d414dde3a965159fb86a937fa356a047bc8fc`, PR #27 head `63e072e3d2ffa5a9c826d9111b2a7ec2d0f43370`, and PR #28 head `7150b97e5ba4ceffb256d16207536749b004a1cc`.
- PR #28 exact-head workflow runs listed above completed successfully; no PR #28 reviews were present.
- #24 and #25 remain open. The reported offer-classification root cause remains unverified.
- GitHub reports main branch protection disabled. Local `/testbed` unavailable in this execution environment.
- No PR merged, no APK released, and no physical-device verification claimed.


### 2026-12-04 — handoff PR governance correction

- First PR #31 change-governance run `47426898574` failed at the mandatory PR-evidence step. The 27 governance-validator unit tests and agent-library validator passed; the PR description was missing the repository's required change-contract sections and baseline/identity/feedback assertions.
- This is a PR-description contract failure, not an application test failure. Correct the PR body to include all mandatory evidence sections and push this session-log update to trigger exact-head CI again.
- Security/policy workflow was still in progress when this entry was written. Re-check the exact latest PR head before reporting final status.


### 2026-12-04 — stale event payload on second governance run

- The second change-governance run `47427012658` still evaluated the original PR body from the earlier synchronize event. The updated PR body was saved after that event had already been created, so the run's `PR_BODY` environment remained stale and the same missing-section errors repeated.
- A further branch commit is being pushed after the PR-body correction to force a new synchronize event with the corrected evidence. This is a workflow/event-ordering observation, not a validator defect.


### 2026-12-04 — align PR evidence with exact governance parser

- Inspected `scripts/check_change_contract.py` after the latest failure. It requires the four Android identity fields as exact `Label: value` lines and the exact continuity assertion text. The PR body has now been corrected to match those checks, and a new branch commit will trigger validation against the corrected event payload.


### 2026-12-04 — versionCode parser formatting correction

- The latest governance run `47427239544` found that `versionCode` was wrapped in Markdown code ticks. The repository parser requires a plain numeric token after `versionCode:`; the PR body now uses `versionCode: 4` without code formatting.
- A new commit is being pushed after this correction so the next synchronize event validates the current PR body.


### 2026-12-04 — final governance re-trigger

- Corrected PR evidence now uses the exact parser contract: plain `Application ID:`, numeric `versionCode: 4`, plain `versionName:`, plain `Signing identity:`, and the exact existing-app continuity assertion.
- The branch now receives this follow-up commit after the PR-body edit. Reconcile workflow runs against the actual branch head; ignore runs whose event payload references an older head.


### 2026-12-04 — narrow PR feedback references to canonical records

- Governance run `47427353125` passed the mandatory PR evidence contract but failed linked-issue validation because the PR feedback section also listed #7, whose canonical issue title prefix is LOC-0004 rather than LOC-0007.
- The PR feedback section now contains only the correctly paired canonical records LOC-0024/#24 and LOC-0025/#25. Broader issues #7 and #15 remain linked in this handoff's task context, outside the PR validator's feedback-record list.
- Trigger a fresh validation against the new head; do not weaken the issue-title validator.


### 2026-12-05 — P0 schema audit: contiguous revision invariant

- Inspected PR #28 Rust migration DDL, typed capture kernel, FFI migration bridge, migration harness and ADR-0016.
- Confirmed that the SQL schema had a unique (evidence_id, revision) constraint but did not enforce that revisions are contiguous and inserted in order. The harness demonstrated a correction inserted as revision 3 after revisions 1 and 2, but did not test a skipped revision.
- Added a BEFORE INSERT trigger in core/kernel/src/migrations.rs requiring NEW.revision = MAX(existing revision for evidence) + 1 (or 1 for the first row).
- Added a migration harness regression test rejecting revision 5 after revision 3; updated ADR-0016 to state the database invariant.
- Resulting PR #28 head: 4606be837bc0e90c6f63e8db69ef6514baf8ba54. Exact-head CI: change-governance run 47451503799 PASS; Rust core run 47451503742, Android debug APK run 47451503758, and security/policy run 47451503792 were IN PROGRESS at last poll. Do not mark the head green until all complete.
- The initial suspicion about cascading deletes was checked against ADR-0016: explicit user deletion is an intentional product capability, and the foreign-key cascades are not called a defect here. Keep deletion behavior explicit and reviewable.
- PR #31 session handoff was created and its PR evidence corrected. Exact head at last update should be re-fetched; a previous governance run failed due missing required PR evidence sections, then exact parser requirements were inspected and PR body updated. Do not rely on stale event payloads.
- /testbed is absent in this execution environment; local Rust/Android tests NOT RUN.
- Next: verify all PR #28 exact-head CI runs, inspect FFI/Kotlin boundary and SQLCipher test semantics, then update #25 and this handoff. No merge, release or device acceptance.


### 2026-12-05 — discovered and reconciled downstream PRs #29/#30

- Re-fetched all repository pull requests rather than relying on the earlier snapshot. Two additional stacked implementation PRs already exist and were missed by the prior handoff: PR #29 (Rust JNI validator) and PR #30 (typed Kotlin payload + atomic SQLCipher persistence API).
- PR #29 prior head 7bfbc87c0fd6d85ee806578e17affa9c5a164bad: Rust core, Android debug APK, Android instrumentation, security/policy and governance runs all PASS. Latest head 9c28b68f97c51069c8b6e9ce8bfed97b5de866fd adds 64 KiB per-string, 40-field and 128 KiB aggregate payload bounds plus rejection of literal `unclassified`; Rust core and governance PASS, Android debug APK and security/policy were still IN PROGRESS at last poll. No independent review. This is the validator boundary only, not persistence.
- PR #30 exact head a5d19240dd0bba93bfac70b96c73fe2967ea5e58: Android debug APK, Android unit/instrumentation, security/policy and governance runs all PASS; no independent review. It adds typed payload codecs, atomic SQLCipher persistence, revision history, reads/review queue and read-time Rust validation. Existing Compose capture UI remains unchanged; existing callers still use legacy note-only path unless they supply a typed classification. No automatic classifier is present.
- PR #29 base branch currently resolves to PR #28 branch head 4606be837bc0e90c6f63e8db69ef6514baf8ba54, while its PR metadata last reported old base SHA 7150b97e5ba4ceffb256d16207536749b004a1cc. Verify the actual merge-base/diff and rerun checks after parent changes before treating the stack as coherent. PR #30 depends on PR #29.
- PR #28 latest head 4606be837bc0e90c6f63e8db69ef6514baf8ba54 includes the new contiguous-revision trigger and test. Rust core and governance passed; Android debug APK and security/policy were still in progress at last poll. Do not claim all green until rechecked.
- P1 in this queue is now review/reconciliation of existing PR #29/#30, not reimplementation of their FFI or persistence API. P2 is the missing Compose capture UI and actual source integration.


### 2026-12-05 — PR #31 evidence parser correction

- The first validation after adding PR #29/#30 details failed because the required Android identity labels must be unbulleted at the start of their own lines, and the known-gaps section requires the literal capitalized word Unverified.
- PR #31 body has been corrected to match the exact parser contract. Trigger a fresh synchronize event with this commit and verify the new workflow run; previous failed runs are stale evidence.
- PR #28 exact-head Android debug APK and security/policy workflows remained in progress at the last poll; do not mark complete until rechecked.


### 2026-12-05 — P1 FFI boundary hardening and stack recheck

- Audited PR #29 JNI validator source after discovering PR #30 already contains the Kotlin persistence API.
- Found two strict-contract issues: literal target kind `unclassified` was accepted even though the canonical contract requires a null discriminator; and JNI payload arrays/strings had no explicit size/count bounds before conversion into Rust-owned structures.
- Added rejection of the literal alias, a 40-field maximum, 65,536 UTF-8-byte per-string maximum and 131,072-byte aggregate payload-field maximum; array count is checked before allocating the Rust Vec. Added Rust unit tests for boundary values, over-limit values, aggregate overflow and the non-canonical alias. Updated the FFI contract documentation.
- PR #29 new head: `9c28b68f97c51069c8b6e9ce8bfed97b5de866fd`. Exact-head Rust core PASS (run `47452494699`); change-governance PASS (runs `47452494748`, `47452529897`, `47452554908`, `47452619999`); Android debug APK run `47452494788` and security/policy run `47452494702` were still IN PROGRESS at last poll.
- PR #28 head `4606be837bc0e90c6f63e8db69ef6514baf8ba54`: Rust core, Android debug APK, security/policy and change-governance all PASS (runs `47451503742`, `47451503758`, `47451503792`, `47451503799` / `47451547874`).
- PR #30 remains at head `a5d19240dd0bba93bfac70b96c73fe2967ea5e58`; it adds Kotlin typed models and atomic SQLCipher persistence but does not wire Compose capture UI. Its base branch now points at PR #29's new head, so reconcile the stale base commit before merge.
- PR #31 handoff head `b95adff8672d7a4e048efb94f0e809c54646e38e`: change-governance PASS (run `47452104679`); security/policy run `47452104690` still IN PROGRESS. The previous PR #31 governance failures were caused by strict PR-body parser requirements; the current body has been corrected and its governance run passes.
- No independent reviews, merges, release APK or physical-device acceptance. `/testbed` absent; local tests NOT RUN.
- Next single task: reconcile the PR #28→#29→#30 branch graph and review the exact diffs; do not start UI work or merge until this stack is coherent and independently reviewed.


### 2026-12-05 — confirmed both stacked branch divergences

- Exact GitHub compare of PR #28 head `4606be837bc0e90c6f63e8db69ef6514baf8ba54` to PR #29 head `9c28b68f97c51069c8b6e9ce8bfed97b5de866fd`: DIVERGED, merge base `7150b97e5ba4ceffb256d16207536749b004a1cc`, PR #29 8 ahead / 3 behind.
- Exact GitHub compare of PR #29 head `9c28b68f97c51069c8b6e9ce8bfed97b5de866fd` to PR #30 head `a5d19240dd0bba93bfac70b96c73fe2967ea5e58`: DIVERGED, merge base `7bfbc87c0fd6d85ee806578e17affa9c5a164bad`, PR #30 10 ahead / 2 behind.
- Do not merge any member of this chain until both dependency edges are reconciled and exact-head checks rerun. Avoid force-pushing existing branches without a reviewed rebase plan; preserve all branch work.


### 2026-12-05 — P0 dependency reconciliation and explicit capture integration

This entry supersedes the older PR #28–#30 stack snapshot above. Always re-fetch live branch heads before acting.

#### Dependency graph reconciled

The prior PR #28 → #29 → #30 branches had stale base commits. Their Git histories were reconciled using merge commits that preserve each previous branch tip as a parent and retain the latest parent implementation:

- PR #28 remains at `4606be837bc0e90c6f63e8db69ef6514baf8ba54`; it includes the v9 next-revision trigger and regression test.
- PR #29 new head: `091a45f059dde2559eed4b14c55d912991877dc1`. Reconciliation merge parents: latest PR #28 head `4606be837bc0e90c6f63e8db69ef6514baf8ba54` and previous PR #29 head `9c28b68f97c51069c8b6e9ce8bfed97b5de866fd`.
- PR #30 new head before PR #32 integration: `afcabdc81db0dce8461cef11b51ffe15ac3d2af2`. Reconciliation merge parents: new PR #29 head `091a45f059dde2559eed4b14c55d912991877dc1` and previous PR #30 head `a5d19240dd0bba93bfac70b96c73fe2967ea5e58`; documentation was corrected afterward to reflect the implemented adapter and actual remaining gaps.
- Live branch comparisons at reconciliation: PR #29 vs PR #28 = ahead 9 / behind 0; PR #30 vs PR #29 = ahead 11 / behind 0. Both PRs report mergeable. Their base SHA metadata may retain the historical creation SHA; use branch-name comparisons and current refs, not stale PR base_sha fields.

Exact-head CI at the last check:
- PR #29 `091a45f...`: Rust core PASS, Android debug APK PASS, security/policy PASS, change governance PASS.
- PR #30 `afcabdc...`: Android debug APK PASS, security/policy PASS, change governance PASS. No separate Rust workflow was listed for this head because the final PR #30 changes are Android/Kotlin/docs and the Rust validator is in PR #29.
- No independent reviews were present. Neither PR is merged.

#### Source-level finding

The main-branch `MainActivity.kt` caller was confirmed to call only `storeSessionNoteWithEvidence(...)`; shared text was therefore stored through the note/session path. The current main source did not contain a universal Offer classifier. The user's installed-APK “everything becomes offer” report remains unverified; do not claim a root cause or fix without the exact installed APK and a reproducible input.

#### PR #32 — explicit capture intent and review queue

[PR #32](https://github.com/ysfclc/Locco/pull/32) is open and draft, stacked on PR #30. Its branch is `feature/locco-explicit-capture-intent-v1`.

Latest observed head at this handoff update: `d18a6ebdd66346d6cc09276c9e1dadd681767cf9`. Re-fetch because further commits may have landed.

Scope:
- Explicit capture intents: Note, Link, Unclassified.
- Incoming Android shared text defaults to Unclassified, never a guessed Note or Offer.
- Explicit Note/Link choices persist a Rust-validated, confirmed `explicit_user` classification through the PR #30 adapter.
- Unclassified stores targetless evidence in the review-needed state.
- A Review tab displays the latest pending classification with original evidence and source provenance.
- Explicit Note/Link review decisions append a new revision; original evidence/history is retained.
- Unit tests cover the intent factory. SQLCipher instrumentation verifies evidence/source in review results and removal from the latest-only queue after correction.
- PR #30 contract/ADR docs now accurately state the validator, persistence adapter and still-pending Compose integration/review UI status.

PR #32 CI at last check:
- Earlier PR #32 head `2c5a682...` failed Kotlin compilation because `EvidenceEntry.excerpt` is nullable at the type boundary. The caller now requires the prepared excerpt before creating the classification; that fix is included in the later branch history.
- A further review-integrity guard now requires the revision the user inspected; stale review decisions fail closed rather than appending over a newer decision.
- The evidence timeline now displays the latest semantic status for loaded evidence IDs without modifying the evidence itself; generation guards prevent stale page loads from hiding newer captures.
- The FFI contract and ADR docs were updated to reflect the PR #32 Compose integration and remaining product/device gates.
- Current branch comparison: 25 commits ahead of PR #30 base, 0 behind.
- Android debug APK run `47540416498`: PASS — Rust libraries built, debug APK assembled/uploaded, Android unit tests passed, and emulator instrumentation completed 38/38 tests with 0 skipped and 0 failed.
- Security/policy run `47540416414`: PASS.
- Change governance runs `47540416497` and `47540976790`: PASS (the latter validates the final PR body).
- PR #31 handoff-document branch head `daf15ca0b7bbb98193d703676e4d78c7e6a80b0c`: governance and security/policy PASS.
- Earlier governance and compile failures are historical runs on earlier heads, not results for the current head.
- No local tests: `/testbed` is not mounted in this session.
- No independent review, emulator walkthrough or physical Redmi test.
- No APK released.

#### Current next steps

1. Re-fetch PR #29, #30, #32 exact heads and exact-head workflow runs. Resolve any failed/cancelled checks; do not assume the previous run applies after a new commit.
2. Review PR #32 code and instrumented tests, especially SQLCipher review query cursor behavior, concurrent refresh ordering, state/loading/error paths, and no data loss on correction.
3. Fix every failing test/check with a regression test. Keep PR #32 draft.
4. Obtain independent review; none is currently recorded.
5. After capture integration is stable, proceed with the full native workspace redesign under #24 (Home/Library/Activity IA, actual design-token usage, complete empty/loading/error/permission states, accessibility and screenshot audit).
6. Reproduce the user's installed APK offer issue once its exact version/build/source SHA and sample are available; until then mark root cause UNVERIFIED.
7. Only then proceed to physical Redmi in-place upgrade and release gates.

No PR #28–#32 merge, signed APK delivery or physical-device acceptance is claimed.


#### Final reconciliation — 2026-12-05

- PR #26 head `001d414dde3a965159fb86a937fa356a047bc8fc`: governance, security/policy and Android debug APK checks PASS.
- PR #27 head `63e072e3d2ffa5a9c826d9111b2a7ec2d0f43370`: Rust core, Android debug APK, security/policy and governance checks PASS.
- PRs #26, #27, #28, #29, #30, #31 and #32 are all still draft and unmerged. No submitted independent review is recorded on any of them.
- PR #28/#29/#30/#32 exact-head checks are green; PR #31's latest governance check passes and its security/policy run `47541081443` was still in progress at the last status check.
- `main` remains `3a2f06d0e5a5bf1178a396af0886a827dbd626e3`; no app source or schema has been merged to main.
- The reported installed-APK offer issue remains unverified. No release-signed APK, in-place device upgrade or physical-device acceptance is claimed.
- The next gate is independent review and safe stack merge planning; after that, proceed with the full native workspace redesign under #24. Do not mark the product complete based only on the current capture vertical slice.


## Update — native workspace preview APK (2026-12-05)

### New implementation stack

- PR #32, `feature/locco-explicit-capture-intent-v1`, current head observed `d18a6ebdd66346d6cc09276c9e1dadd681767cf9`, remains open/draft and is based on PR #30.
- PR #33, [native workspace](https://github.com/ysfclc/Locco/pull/33), branch `product/locco-native-workspace-v1`, current head `aa42e5fa46a1f4217d777703a012db91a8fd7ecb`, remains open/draft and is based on PR #32. It changes the native shell/screens, theme/design system, preferences/settings surface, icons and UX audit documentation. Scope is a first implementation pass for Home / Library / Activity, not proof the entire UX blueprint is accepted or complete.
- PR #33 exact-head checks all passed:
  - Android debug APK run `47542279366`: PASS.
  - Security/policy run `47542279329`: PASS.
  - Change governance runs `47542279326` and `47542333920`: PASS.
  - Android workflow steps include Rust native library build, APK assemble/upload, Android unit tests, emulator boot and instrumentation tests; every listed step passed.
- PR #33 has no submitted independent review. The PR remains draft. CI/emulator success is not physical-device acceptance.

### APK produced and compatibility truth

- Workflow artifact: `locco-debug-apk`, artifact ID `15942615099`, from run `47542279366`.
- Extracted APK SHA-256: `a491cfa4f12ec62bd3ee4f3210b9a0a0c3ad7b315f8692cd9d2a60527b8d34e8`.
- Branch Gradle config sets application ID `com.locco.app` plus debug suffix `.debug`; the actual preview package is therefore `com.locco.app.debug`. Version metadata in the branch is code `4`, name `0.3.1-inspectable-evidence`.
- This debug preview installs alongside the release app; it does not upgrade/replace `com.locco.app` and it has separate Android app storage. Never describe it as an in-place update or as carrying forward the user's existing database.
- APK was extracted and SHA-256 verified in the session. No Redmi Note 12 Pro physical install/upgrade test was performed.
- The user received the preview at `sandbox:/mnt/data/Locco-native-workspace-preview.apk`. Treat that path as session artifact evidence, not a repository release asset.

### Current release gate

- Default branch `main` remains `3a2f06d0e5a5bf1178a396af0886a827dbd626e3`; it does not contain PR #32/#33. Main branch protection is currently reported disabled.
- PRs #26–#33 remain open/draft/unmerged; PR #32 and #33 have no independent review submissions.
- `.github/workflows/release.yml` accepts a `v*` tag or manual dispatch, but requires the tag SHA to be an ancestor of `main`, uses the protected `android-release` environment and requires release signing secrets. Therefore this PR #33 debug artifact is not a distributable signed update.
- Do not trigger a release from old main or bypass the accepted-main-history check to manufacture a misleading APK.

### Next ordered work

1. Review PR #33 implementation against the UX blueprint: verify real end-to-end Home/Library/Activity routes, use of `LoccoTheme` tokens, settings persistence, real counts/state, evidence navigation, empty/loading/error/permission states and preservation of observer controls. Treat CI pass as build/test evidence, not UX acceptance.
2. Review PR #32 and the #27–#30 capture/persistence stack as a whole; reconcile the complete base/head chain and obtain independent review before merging. Do not merge any draft solely to unlock release.
3. Reproduce the reported universal-Offer behavior only against the exact installed APK and sample. Current status remains UNVERIFIED; do not claim fixed from typed capture work alone.
4. Perform physical Redmi Note 12 Pro / Android 14 checks: debug preview can be installed separately, but in-place upgrade/data migration must be tested with the accepted release-signed APK and existing app data.
5. After review, governance and device acceptance, merge the approved stack in dependency order, increment/confirm release version, tag a commit reachable from main and run the protected signed-release workflow.



## Source audit follow-up — PR #33 (2026-12-05)

A direct read of PR #33 source found that the first workspace pass is materially useful but not yet an inspectable/searchable Library:

- `LoccoTheme` is active at the root; System/Light/Dark is persisted through `LoccoPreferences`. This is source-verified. Process recreation and visual/accessibility acceptance remain NOT RUN.
- Home shows real recent evidence and a real review queue preview, but the queue query is `readCaptureReviewItems(limit = 100)`; Home displays `reviewItems.size` as a count. The displayed value is capped at 100 and must not be presented as a true total when the queue exceeds the limit.
- Home evidence cards navigate to the Library root, not to the selected record.
- Library evidence cards in `TimelineScreen` have no click handler. No evidence detail/inspector route exists.
- No full-corpus search or explicit filter UI exists yet; the Library is cursor-paged timeline plus Sessions.
- Activity still uses the existing `ObserverScreen`. Its permission grants, selected-app allowlist, notification-content and visible-UI consent switches, refresh/import and observation detail are preserved and reachable. It remains a long single screen, not a redesigned Activity workspace.
- Settings is deliberately limited to real controls: theme, encrypted storage availability, observation shortcut and Android app settings. No fake backup/export controls were introduced.
- `LoccoWorkspaceScreens.kt` uses semantic Material roles and spacing tokens in its new Home/Library/Settings surfaces, but legacy Capture/Review/Timeline/Observer surfaces still contain literal spacing values; full token consistency is not established.
- The Home/Library/Activity shell, theme and preference wiring build and pass PR #33 exact-head CI, but that is not UX acceptance.

Created [LOC-0034](https://github.com/ysfclc/Locco/issues/34) for the next focused vertical slice: exact evidence detail from Home/Library, full-corpus SQLCipher search with stable pagination, classification history, and correct bounded review-count semantics. No schema or classifier change is required. Keep PR #33 draft until this audit is addressed and independent review is obtained.



## Update — LOC-0034 implementation and fresh preview (2026-12-05)

### PR #35 and exact dependency

- Created PR #35 (https://github.com/ysfclc/Locco/pull/35), draft/open/unmerged, branch feature/locco-evidence-inspector-search-v1, based directly on PR #33's exact head aa42e5fa46a1f4217d777703a012db91a8fd7ecb.
- Final PR #35 head: 8e954f2ddaeaf2cbad09afcdacf0191ecf1c8a9e.
- The PR remains dependent on PR #33 and is not merged into main. Do not treat PR #35's green checks as proof the dependency stack is merged/releasable.

### Implemented LOC-0034 vertical slice

- Home recent-evidence cards now open the selected evidence ID; they no longer route to the Library root.
- Library evidence cards now open a native read-only evidence inspector.
- The inspector reloads evidence and provenance from SQLCipher by stable evidence ID; it displays original excerpt/hash, source title/kind/locator, evidence/source timestamps, evidence/source IDs, and stored classification revision history. Missing fields are presented explicitly as unavailable/not recorded; no values are synthesized.
- Classification history is ordered by revision, newest first. The inspector does not add classifier writes or alter the append-only ledger.
- Library search now queries the full SQLCipher evidence/source corpus across excerpt, source title, locator/URI, and source kind. It uses parameterized SQL with stable keyset pagination; OFFSET is not used.
- Search includes an explicit query limit and loading, empty, no-match and error states.
- The Home review preview asks for 101 records and reports 100+ when that threshold is exceeded. readCaptureReviewItems supports a limit up to 500, so the sentinel is not silently clamped to 100.
- No SQLCipher schema migration, capture semantic change, automatic Offer inference, permission, consent, or Activity-observer change was introduced.

### Exact final verification

All runs below are tied to final commit 8e954f2ddaeaf2cbad09afcdacf0191ecf1c8a9e:

- Android workflow run 47554218804: PASS. Rust native libraries, Gradle configuration, debug APK assembly/upload, Android unit tests, emulator boot and instrumentation tests all completed successfully.
- Security/policy workflow run 47554218815: PASS. Dependency policy, Rust dependency audit, hostile ZIP validator tests, passive observation contract, actionlint workflow validation, foundation structure validation and accidental-secret scan all completed successfully.
- Change-governance workflow runs 47554218845 and 47554235021: PASS.
- Fresh artifact: locco-debug-apk, artifact ID 15946869182, produced by Android run 47554218804.
- APK SHA-256: 241b4ac2d2fe447b5f1688d10c10b098bfb1ab824ad772f95b8ab7319e04d8a9.
- Direct binary manifest inspection: package com.locco.app.debug.preview032, versionCode 5, versionName 0.3.2-evidence-inspector-search.
- The artifact was downloaded, extracted, manifest-checked and hashed in the working container. It is not the previous PR #33 preview or the superseded debug-suffix first 0.3.2 candidate.

### Preview install/data safety

- The final debug preview uses isolated package suffix .debug.preview032, yielding package com.locco.app.debug.preview032.
- This lets the user install this preview next to the previous com.locco.app.debug preview without uninstalling the old one or risking its app-local data. The previews have separate app storage; this new preview does not inherit the previous app's database.
- Release application ID remains com.locco.app. This is a debug preview, not a release-signed APK and not an in-place update.

### Acceptance boundary and next work

- CI emulator instrumentation passed. Manual screenshot/accessibility audit is NOT RUN.
- Physical Redmi Note 12 Pro 5G / Android 14 install and UX acceptance is NOT RUN.
- The universal-Offer behavior remains UNVERIFIED until reproduced against a specific installed build and sample. This PR does not claim that classification issue is fixed.
- PR #35 and its dependency stack remain draft/unmerged; no independent review is recorded.
- Next: install the isolated 0.3.2 debug preview beside the prior install, manually exercise Home → evidence inspector, Library search/pagination/detail/back navigation, and Activity observer controls. Record any device error stack and screenshots. Keep both old and new local data untouched. After independent review and complete dependency-stack acceptance, plan safe merge/release in dependency order; do not bypass the accepted-main-history or protected release-signing gate.


## Update — LOC-0036 Library navigation continuity and 0.3.3 preview (2026-12-06)

### PR #37 dependency and implementation

- [PR #37](https://github.com/ysfclc/Locco/pull/37) is draft/open/unmerged, branch \`fix/locco-library-context-search-v1\`.
- Final PR #37 head: \`80774b66ad86b0149f46c237245ff15e1244a590\`.
- It is based on the exact evidence-inspector head \`8e954f2ddaeaf2cbad09afcdacf0191ecf1c8a9e\`; the dependency stack remains unmerged.
- Feedback issue: [LOC-0036](https://github.com/ysfclc/Locco/issues/36), open. LOC identifier correctly matches GitHub issue number/title.

Implemented:
- Library evidence \`LazyListState\` is hoisted into the parent workspace, above the secondary-route content switch.
- The same state is passed through \`LibraryScreen\` into \`TimelineScreen\`, preserving the visible Library item and offset while the evidence inspector is open.
- Changing search query scrolls the viewport to the top, clears prior results/cursor and increments the existing load generation. The 220 ms debounce and generation guard remain in place.
- An empty failed load displays an explicit load-error state, not the successful no-results message.
- Added \`docs/product/locco-library-context-navigation.md\` with state ownership, data boundaries and manual acceptance checklist.
- Preview identity advanced to package \`com.locco.app.debug.preview033\`, versionCode 6, versionName \`0.3.3-library-context\`. Release application ID remains \`com.locco.app\`.

### Exact final verification

All required CI workflows completed successfully on final SHA \`80774b66ad86b0149f46c237245ff15e1244a590\`:

- Android debug APK workflow \`47607046958\`: PASS.
- Rust native build, Gradle configuration, APK assembly and artifact upload: PASS.
- Android unit tests: PASS.
- Emulator instrumentation: PASS — 40 tests, 0 skipped, 0 failed.
- Security/policy workflow \`47607046966\`: PASS — dependency policy, Rust dependency audit, hostile ZIP tests, passive observation contract, actionlint, foundation structure and secret scan.
- Change-governance workflow \`47607059155\`: PASS — required PR evidence and linked feedback issue validation.
- Fresh artifact \`locco-debug-apk\`, artifact ID \`15969945574\`.
- APK SHA-256 \`8135b311a1d478d16114a53eeebc50a01c2a833813ee80d9f72bbce0ede4564c\`.
- Direct binary manifest inspection: package \`com.locco.app.debug.preview033\`, versionCode \`6\`, versionName \`0.3.3-library-context\`.
- Compiled DEX contains the new Library error-state strings. APK extracted and hash/manifest verified in the working container.

### Install safety and acceptance boundary

- New debug package \`.debug.preview033\` can coexist with the prior \`.debug.preview032\` preview. Separate package means separate app-local storage; it does not inherit the 0.3.2 database.
- This is not a release-signed APK or in-place update. Release application ID remains \`com.locco.app\`.
- Manual Library scroll restoration/search viewport/error-state acceptance is NOT RUN.
- Physical Redmi Note 12 Pro 5G / Android 14 acceptance is NOT RUN.
- No independent review, merge to main, or release is claimed.
- The universal-Offer behavior remains UNVERIFIED until reproduced against a specific installed build and sample.

### Next session

Install 0.3.3 beside the existing previews without uninstalling them. Exercise Library scrolling, open an evidence record, return and verify the same item/offset. Change search while scrolled down and verify the viewport resets to the top. Exercise empty, no-match, loading and database-error states. Keep prior local app data intact; record screenshots and exact errors. Continue to treat physical-device acceptance and independent review as open gates.


## Update — LOC-0038 Activity permission reconciliation (2026-12-06)

### Implementation

- [LOC-0038 / issue #38](https://github.com/ysfclc/Locco/issues/38) records the stale permission-state bug: Activity initialized Android permission grants and local consent preferences once, so returning from Android Settings could leave the screen displaying stale state.
- [PR #39](https://github.com/ysfclc/Locco/pull/39) is open, draft and unmerged. Branch: `fix/locco-observer-permission-resume-v1`.
- PR #39 is stacked on PR #37's exact head `80774b66ad86b0149f46c237245ff15e1244a590`.
- Final PR #39 head: `85f3818fcb032edfe1e6576b671bff9a03b5d592`.
- `ObserverScreen` now registers a `LifecycleEventObserver` with `DisposableEffect`; on `ON_RESUME` it re-reads UsageStats, NotificationListener and Accessibility system grants, plus the two independent Locco content-consent preferences.
- The observer is removed when the composable leaves composition.
- Resume reconciliation does not open SQLCipher, import UsageEvents or write observation history. The explicit Refresh action remains responsible for importing UsageEvents and reloading history.
- No database schema, evidence, observation, classification, permission declaration, allowlist or capture adapter changes.
- Preview identity advanced to package `com.locco.app.debug.preview034`, versionCode `7`, versionName `0.3.4-observer-resume`. Release application ID remains `com.locco.app`.

### Verification and artifact

All required automated workflows completed successfully on exact final PR #39 head `85f3818fcb032edfe1e6576b671bff9a03b5d592`:

- Android debug APK workflow `47636280188`: PASS — Rust native build, Gradle configuration, APK assembly/upload, Android unit tests and emulator instrumentation.
- Emulator instrumentation: PASS — 40 tests, 0 skipped, 0 failed.
- Security/policy workflow `47636280210`: PASS — dependency policy, Rust dependency audit, hostile ZIP tests, passive observation contract, actionlint, foundation structure and secret scan.
- Change-governance workflow `47636280173`: PASS.
- Artifact `locco-debug-apk`, ID `15982610391`.
- APK SHA-256: `bd960072270409f10dd96c3890eaf0c688e4de72e1260fc00e79af8747bae658`.
- Direct binary manifest inspection: package `com.locco.app.debug.preview034`, versionCode `7`, versionName `0.3.4-observer-resume`.
- DEX inspection confirms `LifecycleEventObserver` and `ON_RESUME`; native libraries for arm64-v8a, armeabi-v7a and x86_64 are present.
- APK was extracted and verified at `/mnt/data/Locco-0.3.4-observer-resume-preview.apk` in the execution environment.

### Acceptance boundary and next steps

- Manual Android Settings round trips are NOT RUN.
- Physical Redmi Note 12 Pro 5G / Android 14 acceptance is NOT RUN.
- No independent review, merge, release-signed APK or release acceptance is claimed.
- PR #39 remains draft. Keep it stacked on #37 and do not merge until the dependent stack is reviewed and accepted.
- The next broader product task is a source/history-oriented Activity UX audit and redesign. Audit current code and consent semantics first; preserve existing observer controls and evidence details. Do not treat this small lifecycle fix as completion of the Activity redesign.
- The universal “Offer” classification issue remains UNVERIFIED until reproduced against a specific installed build and sample.


## Update — LOC-0040 Activity sources/history workspace (2026-12-06)

### Implementation

- [LOC-0040 / issue #40](https://github.com/ysfclc/Locco/issues/40) records the UX problem: Activity previously combined permissions, privacy controls, selected apps, refresh/import status and observation history in one long scroll.
- [PR #41](https://github.com/ysfclc/Locco/pull/41) is open, draft and unmerged. Branch: `product/locco-activity-sources-history-v1`.
- PR #41 is stacked on PR #39's exact head `85f3818fcb032edfe1e6576b671bff9a03b5d592`; PR #41 base is `fix/locco-observer-permission-resume-v1`.
- Final source head: `7a5e9fcc6c2bbaedc92acb2e22dd8bde9af71646`.
- Activity now has History (default) and Sources sections. History uses a `LazyColumn` with stable observation IDs and a hoisted `LazyListState`; Refresh is directly available from History. Sources retains all Android grant controls, independent Locco consent preferences, selected-app allowlist and refresh/source overview.
- Switching sections does not call Refresh, import UsageEvents or write observation records. Existing event inspector content and evidence detail fields remain unchanged.
- No database schema, capture adapter, Android permission, observation, consent storage key, release application ID or signing changes.
- Preview identity advanced to package `com.locco.app.debug.preview035`, versionCode `8`, versionName `0.3.5-activity-workspace`. Release application ID remains `com.locco.app`.

### Verification and artifact

All required automated workflows completed successfully for PR #41 source head `7a5e9fcc6c2bbaedc92acb2e22dd8bde9af71646`:

- Android debug APK workflow `47659510007`: PASS — Rust native build, Gradle configuration, APK assembly/upload, Android unit tests and emulator instrumentation.
- Emulator instrumentation: PASS — 40 tests, 0 skipped, 0 failed.
- Security/policy workflow `47659509993`: PASS — dependency policy, Rust dependency audit, hostile ZIP validator tests, passive UI observation contract, actionlint, workflow validation, foundation structure and secret scan.
- Change-governance workflow `47659509976` and final body refresh `47659594948`: PASS.
- Artifact `locco-debug-apk`, ID `15991379617`.
- APK SHA-256: `b378011c4758a249fd352ddbd4b56cb01d718f8b179ce56484ee2e333521c66e`.
- Direct binary manifest inspection: package `com.locco.app.debug.preview035`, versionCode `8`, versionName `0.3.5-activity-workspace`.
- DEX inspection confirms Activity, Sources, History, Recent activity and Configure sources strings; native libraries for arm64-v8a, armeabi-v7a and x86_64 are present.
- APK extracted and verified at `/mnt/data/Locco-0.3.5-activity-workspace-preview.apk` in the execution environment.

### Acceptance boundary and next steps

- Manual section navigation, event inspection, selection persistence and no-import-on-section-switch are NOT RUN on a physical device.
- Physical Redmi Note 12 Pro 5G / Android 14 visual, navigation and accessibility acceptance is NOT RUN.
- No independent review, merge, release-signed APK or release acceptance is claimed.
- PR #41 remains draft and stacked on #39. Keep it unmerged until the dependent stack is reviewed and accepted.
- Next broader work should inspect the observation event model and source-health feedback for truthful coverage/status, not invent live streaming or inferred app actions.
- The universal “Offer” classification issue remains UNVERIFIED until reproduced against a specific installed build and sample.


## Update — LOC-0042 truthful observation source health (2026-12-06)

### Audit and implementation

- [LOC-0042 / issue #42](https://github.com/ysfclc/Locco/issues/42) records the source-health audit: NotificationListener and Accessibility database-write failures were swallowed, and Activity showed Android grants/consent without evidence of adapter lifecycle or successful persistence.
- [PR #43](https://github.com/ysfclc/Locco/pull/43) is open, draft and unmerged. Branch: `feature/locco-observation-source-health-v1`.
- PR #43 is stacked on PR #41's exact head `7a5e9fcc6c2bbaedc92acb2e22dd8bde9af71646`.
- Final source head: `5020aa54794ea7e4fc623a17a427d20e2fd69e6d`.
- Adds `ObservationSourceHealth`, a dedicated local preference store containing only numeric timestamps and fixed adapter keys.
- NotificationListener and Accessibility record connection/disconnection lifecycle events, accepted callbacks, successful writes and generic storage-write failures. The UI shows the last lifecycle event, not a claim of current connectivity.
- Raw exception messages, package names, event IDs, hashes, notification content and screen text are not stored in health preferences.
- A storage failure remains visible until a later successful write.
- UsageStats remains explicit-refresh only. The Activity metric is now labelled Transitions and explains that the number is transitions submitted to the deduplicating store, not guaranteed new rows.
- Adds pure unit tests and Android instrumentation tests for lifecycle interpretation, storage warning resolution and content-free preference values.
- No SQLCipher schema, observation, consent preference, selected-app allowlist, Android permission, adapter scope, release application ID or signing change.

### Verification and artifact

All required automated workflows completed successfully for PR #43 source head `5020aa54794ea7e4fc623a17a427d20e2fd69e6d`:

- Android debug APK workflow `47661085461`: PASS — Rust native build, Gradle configuration, APK assembly/upload, Android unit tests and emulator instrumentation.
- Emulator instrumentation: PASS — 42 tests, 0 skipped, 0 failed.
- Security/policy workflow `47661085318`: PASS — dependency policy, Rust dependency audit, hostile ZIP validator tests, passive UI observation contract, actionlint, workflow validation, foundation structure and secret scan.
- Change-governance workflows `47661085348` and final body refresh `47661105244`: PASS.
- Artifact `locco-debug-apk`, ID `15992821120`.
- APK SHA-256: `e06cf2e5c35e35aa9e543a73499b9dd781e6dea147af8e23c4ffa33c1be664a1`.
- Direct binary manifest inspection: package `com.locco.app.debug.preview036`, versionCode `9`, versionName `0.3.6-source-health`.
- DEX inspection confirms adapter health UI strings and `locco_observer_health_v1`; native libraries for arm64-v8a, armeabi-v7a and x86_64 are present.
- APK extracted and verified at `/mnt/data/Locco-0.3.6-source-health-preview.apk` in the execution environment.

### Acceptance boundary and next steps

- Manual service lifecycle callbacks and storage failure recovery are NOT RUN on physical Android hardware.
- Physical Redmi Note 12 Pro 5G / Android 14 acceptance is NOT RUN.
- Health timestamps describe operational history only; they do not prove current connectivity or guarantee future event delivery.
- No independent review, merge, release-signed APK or release acceptance is claimed.
- PR #43 remains draft and stacked on #41. Keep it unmerged until the dependent stack is reviewed and accepted.
- Next broader work should make observation history source-aware and inspectable, with trustworthy filtering and coverage explanations; do not imply continuous monitoring or infer user actions from missing signals.
- The universal “Offer” classification issue remains UNVERIFIED until reproduced against a specific installed build and sample.
