# LOC-0041 — Truthful observation source health

## Audit finding

Android grant state and Locco consent state do not prove that an observer service connected, received a callback or successfully wrote an observation. Before this change, notification and accessibility persistence failures were swallowed by `runCatching` without any operational status being exposed.

UsageStats is different: it is queried on explicit Refresh over a bounded 24-hour window. Its current return value counts reduced transitions submitted to the deduplicating database store; it is not a count of newly inserted rows.

## Health model

NotificationListener and Accessibility each record only:
- last service connection callback timestamp;
- last service disconnection callback timestamp;
- last accepted adapter callback timestamp;
- last successful storage-write timestamp;
- last storage-write failure timestamp.

The latest lifecycle timestamp is described as the last lifecycle event, never as proof of a currently connected service. A missing callback is described as not yet observed, not as a failure. A storage warning remains visible until a later successful write.

## Privacy boundary

Health state lives in a dedicated local SharedPreferences file, separate from consent and allowlist preferences. It stores only numeric timestamps under fixed adapter keys. It never stores:
- package names or app labels;
- notification title/body or screen text;
- content hashes or event IDs;
- raw exception messages or stack traces.

Storage errors are represented by a fixed, generic timestamped warning. No network, analytics or cloud telemetry is introduced.

## Adapter behavior

- NotificationListener records connection/disconnection lifecycle events and accepted callbacks. Successful database writes and failures update the corresponding health timestamps.
- Accessibility does the same after the existing explicit consent and selected-package checks. The worker still revalidates consent and allowlist immediately before persistence.
- Existing deduplication and encrypted observation storage are unchanged.
- UsageStats remains user-triggered. The Activity label now says Transitions and explains that the number is transitions submitted to the deduplicating store, not guaranteed new rows.

## Acceptance checklist

Automated:
- Pure unit tests cover unknown lifecycle state, last lifecycle event precedence, same-timestamp disconnects and storage-warning resolution.
- Instrumentation tests verify timestamps round-trip through local preferences and that stored values contain no user content or raw errors.
- Android build, unit tests, emulator instrumentation, security/policy and change-governance checks.

Manual:
- Enable each Android service and verify lifecycle timestamps update without changing consent.
- Trigger an allowed notification/accessibility callback and verify received and write-success timestamps update.
- Verify disabling consent or removing an app from the allowlist stops future callbacks from being accepted.
- Verify a storage failure is visible and a later successful write clears the warning.
- Verify no package names, captured text or exception messages appear in health preferences.
- Physical Redmi Note 12 Pro 5G / Android 14 acceptance remains separate.

## Preview identity

The isolated debug preview is `com.locco.app.debug.preview036`, versionCode `9`, versionName `0.3.6-source-health`. Release application ID remains `com.locco.app`. This preview uses separate app-local storage and is not an in-place release update.

## Traceability

Tracked by [LOC-0041 / issue #42](https://github.com/ysfclc/Locco/issues/42). Implementation is stacked on PR #41's exact head. No manual or physical-device acceptance is claimed until it is performed.
