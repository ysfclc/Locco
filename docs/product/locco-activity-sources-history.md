# LOC-0039 — Activity sources and observation history

## Audit finding

The previous Activity screen combined all Android permission grants, Locco consent switches, selected-app configuration, refresh/import status, and recent observations in one vertically scrolling column. This made history expensive to reach and source controls hard to revisit. Observation cards were eagerly composed in the same scroll container.

## Interaction model

Activity is now split into two explicit sections:

- **History** is the default landing section. It shows recent observed signals in a bounded lazy list, with a direct Refresh action and the existing event inspector.
- **Sources** contains Android UsageStats, NotificationListener and Accessibility grant status, the two separate Locco content-consent controls, selected-app allowlist, and source/refresh overview.

The section selection is local UI state. The loaded observations, selected apps, consent values, permission state and search state remain owned by the screen above the section switch. The history LazyListState is also hoisted so switching to Sources and back does not discard the history scroll position.

## Data and privacy boundaries

- Switching sections does not call refresh, import UsageEvents, or write observation records.
- The explicit Refresh action retains its previous import/read behavior.
- Android grants remain separate from Locco's notification-content and visible-UI consent preferences.
- Selected-app preferences and their storage key are unchanged.
- The event inspector retains occurred/received timestamps, source app/package, acquisition method, notification category/content, accessibility labels, coverage, hashes, redaction fields and event ID.
- UsageEvents app-foreground/background transitions remain contextual signals and are not displayed as standalone activity events.
- No database schema, capture adapter, Android permission, package identity or release signing changes.

## Acceptance checklist

Automated:
- Android debug build and artifact identity inspection.
- Android unit tests and emulator instrumentation.
- Security/policy and change-governance checks.

Manual:
- Open Activity; History is visible first and can be refreshed.
- Open an event and verify its full detail remains intact.
- Switch to Sources and verify all three Android grants and both independent consent controls remain present.
- Change selected apps, return to History, then return to Sources; verify selection and history scroll position remain.
- Switch sections repeatedly and verify no implicit UsageEvents import occurs.
- Verify empty, loading and error states.
- Physical Redmi Note 12 Pro 5G / Android 14 visual, navigation and accessibility acceptance.

## Preview identity

The isolated debug preview is `com.locco.app.debug.preview035`, versionCode `8`, versionName `0.3.5-activity-workspace`. Release application ID remains `com.locco.app`. This preview uses separate app-local storage and is not an in-place release update.

## Traceability

Tracked by [LOC-0039 / issue #40](https://github.com/ysfclc/Locco/issues/40) and the draft implementation PR. The implementation is stacked on PR #39's exact head. No manual or physical-device acceptance is claimed until it is performed.
