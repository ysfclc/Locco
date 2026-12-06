# LOC-0038 — Activity permission reconciliation on resume

## Problem

The Activity screen reads Android UsageStats, NotificationListener and Accessibility grants when its Compose state is first created. A user can leave Locco for Android Settings, change a grant, and return to a still-composed screen whose permission labels are stale until manual Refresh.

The Locco notification-content and visible-UI consent preferences are also separate from Android grants. They must be re-read independently; one must never be treated as proof of the other.

## Decision

Use the host Activity lifecycle as the synchronization boundary. When ObserverScreen receives `ON_RESUME`, re-read:

- Android UsageStats access
- Android NotificationListener access
- Android Accessibility service enablement
- Locco notification-content consent preference
- Locco visible-UI consent preference

Register the lifecycle observer with `DisposableEffect` and remove it when the composable leaves composition.

## Data and privacy boundaries

- Resume reconciliation is read-only.
- It does not open the SQLCipher database, import UsageEvents, enumerate new events, or update observation records.
- The explicit Refresh action remains the only UI action that imports UsageEvents and reloads the recent observation history.
- Android system grants and Locco's two independent consent preferences remain distinct.
- Revoking an Android service does not silently erase the user's Locco consent preference or existing history.
- No schema, capture adapter, allowlist, package namespace or release application ID changes.

## Acceptance

Automated:
- Android debug APK builds on the exact candidate SHA.
- Android unit and emulator instrumentation suites pass.
- Security/policy and change-governance checks pass.

Manual:
- Open each Android permission settings page from Activity, change the grant, return to Locco and verify the corresponding status updates without pressing Refresh.
- Verify that disabling Android Accessibility access changes the system-access status but does not clear the separate visible-UI consent preference.
- Verify notification-content and visible-UI consent remain independent.
- Verify resume does not import history; the explicit Refresh action still does.
- Physical Redmi Note 12 Pro 5G / Android 14 acceptance remains a separate gate.

## Preview identity

The isolated debug preview is advanced to `com.locco.app.debug.preview034`, versionCode `7`, versionName `0.3.4-observer-resume`. The release application ID remains `com.locco.app`. This preview is not an in-place release update and uses separate app-local storage.

Implementation note: the current host is `MainActivity : ComponentActivity`, so the `LocalContext` host Activity is a `LifecycleOwner`; the observer is registered only for that owner and safely removed on disposal. If a future host is not a `LifecycleOwner`, no lifecycle observer is attached and that host must provide an explicit lifecycle integration.

## Traceability

Implementation is tracked by [LOC-0038 / issue #38](https://github.com/ysfclc/Locco/issues/38) and [PR #39](https://github.com/ysfclc/Locco/pull/39). The PR remains draft until exact-head automated checks, independent review and manual acceptance are complete.

The baseline application identity and signing statement are recorded in the PR evidence against the exact parent build configuration; the preview suffix/version is a candidate-only change.

The exact base versionCode is written as an unformatted numeric value in the PR evidence so automated change-contract validation can read it.
