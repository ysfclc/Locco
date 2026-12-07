# Locco native workspace — baseline audit and implementation contract

**Status:** historical audit of the PR #32/#33 baseline. The current-main reconciliation below supersedes its implementation-status statements; this document remains useful for the original target architecture.  
**Baseline:** PR #32 head `d18a6ebdd66346d6cc09276c9e1dadd681767cf9`  
**Related:** LOC-0024, LOC-0025, PRs #26 and #32, `locco-product-contract.md`, `locco-ux-recovery-blueprint.md`

## 1. Why this work exists

Locco has working acquisition, encrypted evidence, typed classifications, a review queue and Android observation adapters. The current native shell still presents those capabilities as five unrelated destinations and long scrolling forms. It does not yet feel like one inspectable workspace.

The redesign must bring existing capabilities together without inventing data, weakening consent, hiding provenance or replacing the app. It is not a visual reskin and must not become a generic CRM dashboard. The existing Locco application is extended/repaired; no replacement application is created. This workspace milestone builds on the already-integrated typed capture and review path without replacing it.

## 2. Audited baseline at PR #32

### App shell and navigation

The current Compose shell is a custom `Column`/header/`Box`/bottom `NavigationBar` in `MainActivity.kt`. It has five destinations: Capture, Timeline, Sessions, Review and Activity. Navigation items have empty icon slots, labels only, and the header repeats the current tab name. There is no global search, Settings destination, Home workspace, adaptive navigation, evidence detail route or global capture action.

The shell and most capture/timeline/review/session screens are co-located in the 800+ line `MainActivity.kt`. State ownership, navigation, persistence orchestration and presentation are therefore coupled.

### Capture

The capture composer now has explicit Note, Link and Unclassified intents. Incoming Android shared text defaults to Unclassified. Note uses the session/note transaction; Link and Unclassified use typed SQLCipher persistence. The composer still occupies a full primary tab, displays session-specific UI inline, and has no reusable global capture surface.

### Timeline and Library

Timeline shows evidence joined with source provenance and latest semantic status. It supports bounded paging and stale-load protection. Rows are not yet openable; the user cannot inspect the complete evidence/classification record from the timeline. There is no global search or useful filter system.

The Sessions destination only lists sessions and notes. It is not a Library for all evidence-backed objects. Notes, links, unclassified records and sessions are fragmented across tabs.

### Review

The Review tab displays the latest needs-review classification with source and evidence. It offers explicit Note/Link confirmation and rejects stale revision decisions. It is a useful first slice but is a separate primary tab rather than a coherent workflow connected to Home and Library.

### Activity / Observer

`ObserverScreen.kt` is a single long scrolling screen combining:
- app activity overview and refresh/import;
- UsageStats, NotificationListener and Accessibility system permission links;
- notification-content and visible-UI consent switches/disclosures;
- selected-app search and allowlist;
- recent observation events;
- an event detail dialog.

The source controls are real and must be preserved. Event detail already distinguishes occurred/received time, source app, acquisition method, redactions, notification content, accessibility labels, coverage and the limits of app-visibility signals. The redesign must not collapse these into generic activity cards or claim actions completed when Android only exposed a signal.

### Design system

PR #26 contains `LoccoDesignSystem.kt` with semantic light/dark color schemes, typography, spacing, radii, elevation, motion, density, layout breakpoints and z-index tokens. The PR #32 shell does not use `LoccoTheme`; it defines a separate hard-coded dark Material scheme and multiple screen-specific literal colors. The token system is therefore not the active source of truth.

## 3. Target information architecture

Primary navigation is three destinations:

1. **Home** — the current state of the workspace: a clear capture action, pending review count/preview, recent evidence and concise source-health context. No fake metrics or decorative charts.
2. **Library** — all preserved evidence and typed objects, with search, explicit filters and inspectable detail. Sessions are a grouping/view inside Library, not a separate top-level product identity.
3. **Activity** — observed app activity and the controls that govern it. Permission status, app allowlist, separate content/visible-UI consent, refresh/import status, observation history and event inspection remain explicit.

Secondary destinations/routes:
- **Capture** — a reusable full-screen or modal composer opened from Home and global capture entry points. It retains explicit Note/Link/Unclassified intent and the PR #32 persistence boundary.
- **Review queue** — opened from Home and Library. It retains latest-only queue semantics, source/evidence provenance, explicit decisions and expected-revision protection.
- **Evidence detail** — opened from Library/Activity and connected to related source/classification records. It distinguishes raw evidence, deterministic fields, user decisions, model interpretation and missing/redacted content.
- **Settings** — only real settings may be exposed. First implementation may include appearance (System/Light/Dark), app/storage status and a shortcut to Android app settings. Do not invent backup/export/restore/delete controls before those workflows exist.

## 4. Core interaction model

- Capture is globally reachable; it is not a separate silo.
- Every Library row is openable. Detail view exposes what was captured, when, from where, acquisition method, hash/coverage, current semantic classification, review state, revision history and supporting evidence where available.
- Home surfaces unresolved work and recent records; it never invents activity or counts.
- Review is a decision flow over preserved evidence. Corrections append revisions. Unknown stays unknown.
- Activity separates source configuration from observation history and clearly distinguishes permission-required, enabled, partial, unavailable, stale, revoked and error states.
- Global navigation and overlays must survive process recreation where appropriate; no navigation path may reset the database or clear form state unexpectedly.
- Android system permissions remain user-granted. The app must re-check actual grants on resume; a stored consent preference is not proof that Android permission is enabled.

## 5. Design system contract

- `LoccoTheme` is the only Material color/typography/shape source.
- All screens consume semantic Material roles and `LocalLoccoPalette`; no screen-level hard-coded palette.
- Use `LoccoSpace`, `LoccoRadii`, `LoccoElevation`, `LoccoMotion`, `LoccoLayout` and `LoccoBreakpoints` consistently.
- Light and dark themes must both be coherent; system theme is default. User override is persisted only when implemented end-to-end.
- Compact/expanded layouts must be intentional. The compact phone layout is the primary target; larger widths use a readable constrained content width.
- Touch targets remain at least 48dp. Typography supports font scaling and content descriptions. TalkBack order and focus are deliberate.
- Motion communicates transitions and state changes; no ornamental animation that delays capture or obscures evidence.

## 6. Implementation sequence

### UX-1 — Shell and theme foundation
- Bring the PR #26 token system into this stack and apply `LoccoTheme` at the root.
- Replace the five-item label-only nav with Home/Library/Activity and adaptive compact/expanded shell.
- Introduce typed secondary destinations for Capture, Review, Evidence detail and Settings.
- Preserve all current state and navigation actions.

### UX-2 — Home workspace
- Show actual pending-review count and a small set of recent evidence records.
- Add a clear global capture action.
- Add concise, real source-health summary; do not infer availability from stored consent alone.
- Include correct loading, empty, storage-error and permission-needed states.

### UX-3 — Library and evidence inspector
- Combine evidence and sessions in one Library with clear views/filters.
- Add local database-backed search across evidence excerpt, source title, locator and source kind; avoid filtering only the currently loaded page.
- Make every evidence row openable.
- Implement evidence detail with source/provenance, classification, revision history, redactions/coverage and supporting references.
- Preserve cursor pagination and semantic labels.

### UX-4 — Activity and source controls
- Separate source configuration from observation history within Activity.
- Preserve app allowlist, UsageStats/notification/accessibility grants, notification-content preference, visible-UI consent and disclosure.
- Make each source's scope, state, limitations and last refresh explicit.
- Preserve event detail's occurred/received timestamps, source app, acquisition method, redactions and content-availability explanations.
- Keep app-visibility transitions contextual; do not promote them to user actions.

### UX-5 — Settings and release-quality states
- Add only implemented appearance and app/storage controls.
- Verify theme persistence and process recreation.
- Complete loading/empty/error/offline/permission/revoked/partial states.
- Audit TalkBack, font scaling, contrast, keyboard/focus, touch targets and responsive layout.
- Capture screenshots of primary and edge states at exact candidate SHA; revise any generic/admin-looking surface.

## 7. Data and compatibility rules

- No new semantic inference is introduced by this UX work.
- No direct Kotlin writes to classification tables; all semantic decisions go through the Rust validator and typed SQLCipher repository.
- No backfill or relabeling of legacy evidence.
- Preserve source/evidence IDs, hashes, timestamps, redaction metadata, classification revisions, sessions and observation records.
- Preserve package `com.locco.app`, versioning and signing lineage. No database reset or destructive migration.
- All UI counts and status badges must be derived from actual persisted records or actual Android permission state.

## 8. Acceptance gates

- Every primary and secondary route works end to end; no dead buttons or inert settings.
- Home, Library and Activity share one coherent design language and navigation model.
- Capture, review and detail are globally reachable and preserve existing capabilities.
- Search queries the database across the full corpus and paginates without OFFSET drift.
- Evidence inspector proves what Locco actually captured and what remains unavailable.
- Existing Android observation permissions/consent and event detail behavior are preserved.
- Light/dark, compact/expanded, empty/loading/error/permission states pass visual and accessibility review.
- Rust, Android unit, SQLCipher instrumentation, emulator and security/policy checks pass on the exact candidate SHA.
- Independent review is recorded. Physical-device behavior remains separately marked NOT RUN until tested.

## 9. Explicit non-goals for this milestone

- Native browser, DOM Stitching, Model Hub, local model runtime and general capability compiler.
- Automatic semantic classifier or model-authorized actions.
- New third-party app integrations or hidden observation.
- Cloud services, paid APIs or mandatory subscriptions.
- Fake settings for backup/export/restore/delete that do not exist.
- Replacing the product with a CRM, notes app, dashboard or collection of unrelated feature tabs.

## 10. Current implementation truth

PR #32 provides a passing functional capture/review slice at `d18a6ebdd66346d6cc09276c9e1dadd681767cf9`: Android debug build, unit tests, 38 emulator instrumentation tests, security/policy and governance all pass. PR #26's design tokens and blueprint are still in a separate draft branch. The UX redesign described here has not yet been implemented or visually accepted. No physical-device test or release APK is claimed.

## 11. Current-main reconciliation — 2026-12-07

The sections above describe the earlier PR #32/#33 baseline and must not be read as a description of today's main branch. A source audit of main at cb28bdcbca35bdc407b7284c3949385b448a4dec confirms:

- The shell now has Home / Library / Activity primary navigation, a global capture action, and secondary Capture, Review, Evidence detail and Settings routes.
- LoccoTheme is applied at the app root with persisted System / Light / Dark appearance.
- Capture uses typed Note / Link / Message / Document / Unclassified intent and the schema-v9 classification persistence path. Shared arbitrary text enters Review instead of being silently assigned a semantic type.
- Home surfaces recent evidence and pending review; Library supports evidence search/paging, sessions, clickable evidence details and classification history.
- Activity separates Sources and History, rechecks permission/consent state on resume, and shows local observation-source health for notification and Accessibility adapters.
- Observer health records lifecycle/callback/write timestamps and bounded storage-error state without retaining captured text or raw exception messages.

Still not complete or not device-verified:

- This is not a full visual/accessibility acceptance. Exact emulator screenshots, font scaling, TalkBack, contrast, responsive layouts and the physical Redmi walkthrough remain to be recorded.
- The full entity/relationship workspace, native browser, DOM observation/Stitching, rich Model Hub, local inference/context compiler and generic durable action engine are not complete.
- The reported universal Offer behavior remains unverified against the exact APK and input; schema-v9 prevents unsafe generic promotion but does not prove the user's installed-build report has been reproduced.
- Export/backup/restore and complete deletion/recovery semantics remain incomplete.

The next recovery work must build on this current implementation, not replay the old PR #32/#33 stack or treat its earlier baseline as current.
