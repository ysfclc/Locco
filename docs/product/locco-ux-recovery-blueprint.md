# Locco UX recovery blueprint

**Status:** Proposed design contract for LOC-0024 and LOC-0025  
**Baseline:** main at `3a2f06d0e5a5bf1178a396af0886a827dbd626e3`  
**Scope:** Android-native workspace, explicit capture semantics, and observation clarity  
**Not a release specification:** screen implementation remains gated on product-model review and CI/device evidence.

## 1. User goals and jobs

| User goal | Job to be done | Primary flow |
|---|---|---|
| Keep something useful | Capture a thought, link, or shared item without navigating a form-heavy dashboard | Global Capture → choose intent/type → review → save |
| Understand what Locco knows | See recent captures and activity with source and time clearly visible | Home → recent item → detail |
| Find something later | Search and narrow by meaning/type/source/date | Library → search/filter → item |
| Correct a misunderstanding | Resolve uncertain content without losing original evidence | Review queue → inspect evidence → confirm/change type |
| Understand cross-app observation | See what Locco can observe, what is enabled, and what was actually recorded | Activity → source/app → signal details |
| Stay in control | Pause/revoke collection and understand what data is retained | Activity → source controls/privacy detail |

**Product principle:** Locco is a personal, evidence-backed workspace — not a CRM, sales pipeline, admin console, or generic activity dashboard.

## 2. Evidence model and semantic entity schema

### 2.1 Four separate namespaces

The current implementation and ADRs distinguish these layers. They must remain distinct in code, storage and UI.

| Namespace | Meaning | Examples |
|---|---|---|
| Acquisition | How material entered Locco | manual text, Android share, notification listener, Accessibility, UsageEvents, file import, browser capture |
| Evidence | Immutable material and provenance | bounded text, selected DOM, content hash, source ID, event/receive time, redactions |
| Observation | A source signal the adapter actually saw | notification received, screen changed, accessible control clicked, app foregrounded |
| Interpretation | A versioned proposal or confirmed meaning | note, link, message, offer, task, transaction, person, place |

Source kind, notification category, package name and Android event type are provenance/observation metadata. They are never semantic entity discriminators.

### 2.2 V1 content artifacts

| Type | Required fields | Optional fields / validation |
|---|---|---|
| note | non-empty body, max 64 KiB | title max 240 UTF-8 bytes |
| link | valid HTTP(S) URL with host and no embedded credentials | title, domain |
| message | non-empty body | sender, conversation ID, participants only when source supplies them |
| document | stable source/evidence reference and content hash or bounded extracted text | filename, MIME type, title, size and extraction status |

Each artifact has its own payload contract. A generic text blob is not a substitute for every type.

### 2.3 Domain entities and Offer

The canonical product contract includes people, places, organisations, objects, products, messages, files, transactions, offers, tasks and events as connectable domain objects. Each type must have a registered, versioned schema before it can be created as a confirmed entity. The generic legacy entities.kind string is not sufficient validation by itself.

Offer remains a valid domain type; it is **not** a default capture bucket. The first typed offer payload requires:
- non-empty issuer/source identity;
- non-empty description;
- at least one immutable evidence reference;
- a versioned offer schema;
- optional value as integer minor units and a three-letter uppercase currency code (registry membership/minor-unit metadata still needs a versioned currency registry);
- optional validity interval with non-negative timestamps and start no later than end;
- optional bounded terms.

Source-specific offer extensions must declare their own typed fields and validators. A ride-offer adapter must preserve exposed amount, pickup and destination rather than silently dropping them. If required source-specific fields are missing, the candidate stays in Review.

### 2.4 Observation kinds

| Observation kind | Meaning | Not a claim that |
|---|---|---|
| notification_received | Android delivered a notification | the content is a message, offer or transaction |
| screen_state_changed | an accessible screen/window changed | the user completed an action |
| control_clicked | Android exposed an accessible control-click event | a remote transaction succeeded |
| container_scrolled | an accessible container scroll was observed | any particular item was selected |
| app_foregrounded | an app became visible | meaningful activity occurred inside it |
| app_backgrounded | an app left foreground | the user completed or abandoned a task |

Observations retain source package, event/receive time, acquisition method, redactions and completeness. They are not promoted to domain entities without a separate interpretation supported by evidence.

### 2.5 Classification and review envelope

Every interpretation candidate is linked to immutable evidence and records:
- schema version;
- optional typed target (one artifact kind or one validated domain payload);
- method: explicit_user, deterministic_rule, structured_source or model_suggestion;
- optional confidence in integer basis points from 0 to 10,000;
- review state: needs_review, confirmed or rejected;
- human-readable reason whenever review or rejection is required.

Rules:
1. A confirmed/rejected classification has exactly one typed target and a derivation method.
2. An unclassified item has no target and no derivation method; it is explicitly needs_review.
3. Explicit user choices do not carry a fabricated model confidence score.
4. Deterministic rules, structured-source extractors and model suggestions record confidence.
5. A model suggestion cannot be stored as confirmed without a separate explicit-user confirmation.
6. Rejected and review-needed candidates retain a reason.
7. Corrections create a new interpretation revision; original source/evidence is never overwritten.
8. Multiple interpretations may reference the same evidence; one source can produce several observations and entities.

### 2.6 Safe V1 capture behavior

1. Opening the explicit note composer creates a note because the user chose that task.
2. A URL-only Android share may offer a validated link candidate; the original shared text is preserved.
3. Arbitrary shared text has no semantic type from the transport. It requires a user choice or enters Review.
4. Notification adapters create notification observations, never inferred offers/messages/tasks.
5. Accessibility adapters create exact screen/control/scroll observations with completeness metadata.
6. UsageEvents creates contextual app-activity observations only.
7. Promotional or offer-like words alone never classify content as an offer.
8. A structured source adapter may propose an offer only when its versioned schema validates the payload and required evidence. Model suggestions remain reviewable.
9. No generic fallback or silent promotion exists.

## 3. Information architecture

### Primary navigation
- **Home** — a calm, useful overview: review-needed items (only when present), recent captures, and a compact observation summary. One primary action: Capture.
- **Library** — searchable saved entities, grouped/filterable by explicit type, source and date. Item details preserve provenance.
- **Activity** — observed Android signals and connected-app controls, clearly separated from user-created notes and semantic entities.

### Global Capture
A single, prominent capture entry point opens a focused task surface. Capture choices are explicit:
- Write a note
- Save a link
- Share/import content (type must be confirmed or sent to Review)
- Review incoming Android notification/UI observations (when enabled)

The capture surface asks for intent before asking for metadata. Source title/URL are secondary details, not the primary form. Saving is explicit and the user sees the destination type and destination location before commit.

### Review queue
A focused review list for `unclassified` records. Each row shows a safe excerpt, source app/site, time, reason for uncertainty and suggested types (if any). Review opens a type-specific form; the user can confirm, correct, or discard the interpretation while preserving evidence. No item is automatically turned into an offer.

### Detail view
A content-first page with the semantic item first, then source/provenance, capture time, classification method, confidence/review state and linked evidence. Raw observation payloads and technical metadata remain secondary.

## 4. Component inventory and interaction states

| Component | Purpose | Required states |
|---|---|---|
| App shell / top bar | Persistent identity, current destination, Capture action | default, scrolled, compact/expanded width |
| Bottom navigation | Home / Library / Activity | selected, unselected, focus, disabled |
| Capture launcher | Starts one capture task | default, pressed, disabled while saving |
| Capture type picker | Makes intent explicit | unselected, selected, disabled, focus |
| Typed capture form | Validated type-specific fields | pristine, editing, validation error, submitting, success, failure, read-only |
| Entity list row | Human-readable saved item | default, selected, pressed, loading placeholder, unavailable |
| Provenance line/chip | Source, time and capture method | present, partial, unavailable, redacted |
| Review card | Surfaces uncertain content | pending, suggestion, selected, resolved, error |
| Search/filter controls | Find content by type/source/date | idle, focused, query, empty, loading, error |
| Permission/source row | Explain and control Android collection | off, permission needed, enabled, paused, unavailable, error |
| Empty state | Explains what can happen next | first run, no results, no activity, no review needed |
| Inline banner / snackbar | Communicates persistent/transient outcomes | info, success, warning, error, dismissible |
| Detail provenance section | Audit trail without dominating content | complete, partial, redacted, unavailable |

Material components supply much of the focus/disabled/pressed semantics. Custom components must not invent smaller touch targets; interactive targets remain at least 48dp. Async content uses stable skeleton geometry; errors retain user input and expose retry/recovery.

## 5. Screen state matrix

| Screen | Entry | Empty | Loading | Error | Success / recovery |
|---|---|---|---|---|---|
| Home | App launch / bottom nav | Friendly first-capture prompt; no fake data | Skeleton for recent items | Persistent local-storage banner with retry | Recent items; review queue only when pending |
| Capture | Global action / Android share | Empty composer with explicit choices | Save progress; prevent double submit | Inline field error; preserve draft | Typed item summary and link to destination |
| Library | Bottom nav / detail back | No saved items explanation | Skeleton list | Retry without losing search/filter | Searchable type-specific results |
| Review | Home review card / Library filter | “You're all caught up” | Skeleton review rows | Preserve pending items and retry | Confirm/correct with provenance intact |
| Detail | Home / Library / Review | Not applicable | Load evidence and provenance skeleton | Partial detail with retry; never invent fields | Corrected interpretation revision, immutable evidence |
| Activity | Bottom nav | No sources selected / no observations yet | Refresh progress | Source-specific failure; other sources remain visible | Updated signal history and source health |

## 6. Design tokens and usage contract

The Compose implementation begins in `android/app/src/main/java/com/locco/app/LoccoDesignSystem.kt`. Tokens are semantic, not screen-specific:
- Color: Material 3 light/dark roles plus success, warning, danger, info, border, raised surface and disabled text.
- Type: five base sizes (28, 20, 16, 14, 12sp) with weight/line-height variants.
- Spacing: 4dp base scale; 8/12/16/20/24/32/40/48dp.
- Radii: 8/14/20/28dp.
- Elevation: 0/2/8dp, with tonal surfaces preferred over heavy shadows.
- Motion: 160/240/360ms with centralized enter/exit easing.
- Layout: compact/medium/expanded breakpoints, 720dp content max and responsive gutters.
- Density: comfortable/compact presets; neither may reduce touch targets below 48dp.
- Z-order: content/sticky/sheet/dialog layers.

Components must consume `MaterialTheme.colorScheme`, `MaterialTheme.typography`, `MaterialTheme.shapes`, `LoccoSpace`, `LoccoLayout`, `LoccoDensity`, `LoccoMotion` and `LoccoZIndex`. No component-local hex colors or arbitrary spacing/radius values.

## 7. Release-quality acceptance

- Build and tests pass at the exact reviewed SHA.
- Every acquisition path maps to its actual provenance type; every semantic entity has a closed discriminator and field validation.
- Ambiguous shared content enters explicit review, never a catch-all domain entity.
- Source/evidence round-trip and remain immutable across correction/restart.
- Regression corpus includes ordinary messages, links, receipts, appointments, notifications, app UI snapshots, usage signals, promotional copy and ambiguous text. The classifier must prove that unrelated inputs do not become offers.
- Contrast is measured for all text/control pairs in light and dark themes; target WCAG AA.
- TalkBack, dynamic type, keyboard/focus, 48dp targets and 320/768/1024/1440/1920dp layouts are checked.
- Empty/loading/error/offline/permission/partial/redacted states are exercised.
- Screenshots are captured from emulator at the exact SHA; physical-device verification is recorded separately.
- No APK is produced until the project's full APK gate is green.

## 8. Self-critique and known unknowns

**What looks 2004 today?** The existing default is a note/session form, with separate timeline, sessions and permission-heavy Activity destinations. The current source groups several responsibilities in a large `MainActivity.kt`; the current visual hierarchy has not yet been assessed with screenshots.

**What data is being coerced?** The inspected current main adapters do not contain a semantic offer classifier. `shared_text` is acquisition provenance; notification `category` is Android metadata. The user-reported offer behavior is not explained by those inspected files and remains unverified. It may be from another branch/build or downstream projection.

**What state is missing?** The current screens do not yet expose an explicit unclassified review flow or type-specific entity detail. Complete component state, light/dark, adaptive, accessibility and screenshot audits remain pending.

**Assumptions requiring product confirmation:** The V1 discriminator set above is derived from the acquisition paths present in current main and ADR-0014. It intentionally excludes speculative CRM entities. The exact desired set of user-level semantic entities beyond these observed source types remains a product decision; do not silently add offer/task/transaction categories.


## 2026-12-05 implementation status

This blueprint is now complemented by [the native workspace audit and implementation contract](locco-native-workspace-audit.md).

- PR #26 introduced the token source and initial blueprint but did not change app screens.
- PR #32 now provides explicit Note/Link/Unclassified capture, a provenance-backed Review route, append-only correction decisions and timeline semantic status. Its exact-head Android, unit, instrumentation (38/38), security/policy and governance checks pass.
- The token file is being brought into the main capture-integration stack as part of the next native workspace milestone. It is not yet the active app theme.
- The proposed Home/Library/Activity information architecture remains a design target until implemented and visually/accessibility reviewed.
- No physical-device visual acceptance, independent review, release APK or full workspace redesign is claimed.

## Current-main reconciliation — 2026-12-07

The historical 2026-12-05 status above is superseded by current main. Home / Library / Activity, LoccoTheme, typed capture, Review, evidence search/detail, Activity Sources/History and local source health are now present in the main application. The Home review affordance currently still appears with zero pending items; the recovery PR #46 corrects that misleading state.

This does not constitute a complete visual or accessibility redesign. Screenshot review, TalkBack, contrast, font scaling, adaptive widths and physical Redmi acceptance remain outstanding. The full entity graph, native browser/DOM, Model Hub, local intelligence/context compiler and verified capability execution are not implemented. The Offer classification report remains unverified against the exact installed APK.
