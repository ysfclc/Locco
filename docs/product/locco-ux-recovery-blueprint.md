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

### 2.1 Separate acquisition from meaning

The current code already distinguishes some of these concepts:
- `SourceEntry.kind` is acquisition provenance (for example `manual_text` or `shared_text`), not a semantic entity type.
- `EvidenceEntry` is immutable captured content linked to one source and a content hash.
- `AppObservation` records Android-originated signals, including source package, event type, occurred/received times, acquisition method, redaction metadata, optional content, screen and target details.
- ADR-0004 requires immutable evidence to remain separate from later interpretations.
- ADR-0014 requires provider-neutral typed events and honest representation of source capability/coverage.

**Do not reuse acquisition method, Android notification category, package name, or a UI label as a semantic entity discriminator.** An Android notification category such as `msg` is not proof that the content is an offer, task, transaction, or appointment.

### 2.2 V1 semantic discriminators

Every user-facing saved item has exactly one discriminator from this closed union. A source/evidence record can exist before semantic interpretation; it must then be explicitly represented as `unclassified` and appear in Review. No silent default is permitted.

| Discriminator | Purpose | Required fields | Optional fields / validation |
|---|---|---|---|
| `note` | User-authored thought or note | `body: string` (non-empty, max 64 KiB) | `title: string?` (max 240 UTF-8 bytes); user-created or explicitly chosen |
| `link` | A web resource | `url: URI` | `title: string?`, `domain: string?`; HTTP(S) only, host required, no embedded credentials |
| `message` | A message with message semantics | `body: string` (non-empty) | `sender: string?`, `conversationId: string?`, `participants: string[]?`; only populate sender/participants when the source provides them |
| `notification` | An Android notification receipt | `sourcePackage: package-name`, `postedAt: epoch-ms`, `receivedAt: epoch-ms` | `category: string?`, `title: string?`, `body: string?`; content only when the separate content-capture permission is enabled |
| `screen_observation` | A bounded accessible UI snapshot or interaction signal | `sourcePackage: package-name`, `eventType: enum`, `occurredAt: epoch-ms`, `receivedAt: epoch-ms`, `snapshotStatus: available/partial/unavailable` | `screenClass: string?`, `targetLabel: string?`, `targetClass: string?`, `contentHash: sha256?`; preserve redaction/completeness metadata |
| `app_activity_signal` | Android usage/lifecycle context, not a claim about user intent | `sourcePackage: package-name`, `eventType: enum`, `occurredAt: epoch-ms`, `receivedAt: epoch-ms` | `activityClassName: string?`; show as context, not a meaningful event without supporting evidence |
| `unclassified` | Explicit triage state when evidence cannot justify one semantic type | `evidenceIds: string[]`, `reason: enum`, `triageStatus: pending/confirmed/rejected` | `suggestedTypes: discriminator[]`, `confidence: 0..1?`, `reviewedAt: epoch-ms?`; never silently promote a suggestion |

**Not in the first schema:** offer, transaction, appointment, task, receipt, person, company, or product. They are domain entities that need their own validated fields and real user need. In particular, an `offer` must not be inferred from generic promotional language or notification metadata. If later approved, it needs a dedicated schema (issuer, offer description, value/discount with currency where applicable, validity window, terms, source evidence) and explicit confirmation until precision is demonstrated.

### 2.3 Common envelope and provenance

Each semantic entity is wrapped by a versioned record:
- `id: UUID`
- `schemaVersion: integer`
- `type: discriminator`
- `createdAt: epoch-ms`
- `sourceIds: UUID[]` (one or more acquisition sources)
- `evidenceIds: UUID[]` (one or more immutable evidence records)
- `classificationMethod: explicit_user | deterministic | model_suggestion`
- `confidence: number?` (0..1; required for model suggestions, absent for explicit user choice)
- `reviewState: confirmed | needs_review`
- `revision: integer`

Validation runs before persistence. Invalid records produce field-specific errors and are not written. Corrections create a new interpretation revision; original source/evidence is never overwritten. Duplicate detection uses source/evidence identity and canonical URL where applicable, not text similarity alone.

### 2.4 Classification rules

1. Manual note composer explicitly creates `note`.
2. A validated HTTP(S) URL explicitly captured as a link creates `link`; a paragraph containing a URL does not automatically become only a link.
3. Android notification adapter creates `notification`, never an inferred offer/message/task.
4. Accessibility adapter creates `screen_observation` with its exact event type and completeness status.
5. UsageEvents adapter creates `app_activity_signal`; it is contextual evidence, not a claim about what the person did inside the app.
6. Android `ACTION_SEND text/plain` content is not semantically typed by the transport. If deterministic parsing cannot justify a type, require the user to select a type or save as `unclassified` for triage.
7. Model suggestions are proposals only. Low confidence, competing candidates, missing required fields, or contradictory evidence force `unclassified`.
8. `offer` is not a V1 discriminator and cannot be emitted by a fallback rule.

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
