# LOC-0036 — Library context and search navigation

## Decision

The Library evidence list owns one stable scroll state for the lifetime of the parent Locco workspace. Secondary routes such as the evidence inspector may replace the visible screen, but must not destroy the user's list position.

## Implementation

- `LoccoCore` creates the Library evidence `LazyListState` above the secondary-route content switch.
- `LibraryScreen` forwards that exact state to `TimelineScreen`.
- `TimelineScreen` binds it to the evidence `LazyColumn`.
- Opening evidence changes only the secondary route and selected evidence ID. Returning reveals the same list state.
- A changed search query scrolls the viewport to item zero, clears the previous result set/cursor and increments the timeline generation.
- The existing debounced reload remains responsible for fetching the new query. Generation checks prevent prior-query responses from replacing the new result set.
- An empty failed load is rendered as an error, not as a successful no-results state.

## Data and product boundaries

- No database reads or writes are added by the list-state work.
- No SQLCipher schema, migration, evidence, source, classification or capture behavior changes.
- No permissions, observation sources, Activity controls or consent behavior changes.
- No automatic semantic inference or Offer classification is introduced.
- Release application ID remains `com.locco.app`; preview-only package/version is advanced to `com.locco.app.debug.preview033`, versionCode 6, versionName `0.3.3-library-context` for safe side-by-side installation.

## Acceptance checklist

Automated:
- [ ] Android debug APK build passes on the exact candidate SHA.
- [ ] Android unit tests pass on the exact candidate SHA.
- [ ] Emulator instrumentation tests pass on the exact candidate SHA.
- [ ] Security/policy and change-governance checks pass on the exact candidate SHA.

Manual:
- [ ] Scroll Library to a known record; open it; return; verify the same item and offset.
- [ ] Scroll down; change search; verify results begin at the top.
- [ ] Verify a previous-query in-flight response cannot append to the new query.
- [ ] Verify empty library, no matches, loading and database failure are distinguishable.
- [ ] Physical Redmi Note 12 Pro 5G / Android 14 acceptance.

CI success does not replace the manual checks above.
