# Deterministic local context preparation — v1

## User outcome

A user can describe a topic or task and ask Locco to prepare relevant material already preserved in the encrypted library. The result is a bounded evidence pack with direct provenance back to the original records.

This is a retrieval and preparation capability. It does not answer the user's question and it does not imply that a language model is running.

## Flow

1. User opens **Prepare context** from Home.
2. User enters a question or topic.
3. Locco reads at most the 500 most recent records through the existing timeline API.
4. The compiler tokenizes the query with Unicode letter/number boundaries.
5. Candidate excerpts are ranked deterministically:
   - exact full-query phrase bonus;
   - per-term title match (7 points);
   - per-term source locator match (5 points);
   - per-term excerpt match (2 points);
   - per-term source-kind match (1 point).
6. Duplicate content hashes are collapsed, retaining the newest evidence record and its source reference.
7. At most 20 evidence chunks are admitted under 55% of the requested context budget.
8. The UI reports scanned, matched and omitted counts, estimated budget use, matched terms, and each original evidence/source reference.
9. The user can open the original evidence detail from every included chunk.

## Trust boundaries

- All retrieval runs on-device against the encrypted local database.
- No evidence text is sent to telemetry, a remote API, or a model runtime.
- The compiler does not infer entities, classify sensitive content, generate summaries, or produce factual answers.
- Evidence excerpts are treated as source material, not verified claims.
- The UI explicitly says that no model has been called.
- Every included excerpt retains its evidence ID, source ID, source title/kind, locator and capture timestamp.

## Limits

- Corpus: 500 most recent timeline records per run. This is a known bounded v1 limitation, not full-library search.
- Query: maximum 512 UTF-8 bytes.
- Excerpt: maximum 1,200 characters per chunk.
- Chunks: maximum 20.
- Budget: 55% of the supplied context-token budget reserved for evidence.
- Token estimates: UTF-8 byte estimate (ceil(bytes / 4)), not tokenizer-exact.
- Ranking: lexical only; no semantic embedding or AI model.

## Acceptance checks

- Ranking is deterministic and title/locator matches outrank body-only matches.
- Duplicate content hashes retain the newest evidence record.
- Evidence token budget is never exceeded.
- Evidence without a readable excerpt is not included.
- Invalid or punctuation-only queries fail with a visible error.
- Included records can be opened in the existing evidence inspector.
- Existing package identity, schema, capture flows and observer permissions remain unchanged.

## Next stages (not implemented by v1)

1. Full-corpus incremental index with stable pagination and deletion invalidation.
2. User-controlled context pinning and explicit inclusion/exclusion.
3. Entity resolution with confidence and source provenance.
4. Model adapter behind explicit user consent, with schema-constrained output and uncertainty states.
5. Evaluation harness measuring retrieval precision, coverage, duplicate leakage, truncation and provenance integrity.


## CI verification correction — 2026-12-10

The first PR #49 Android run built all three Rust FFI ABIs and completed Gradle `assembleDebug` successfully, but stopped in `scripts/verify-android-apk.sh` before unit/instrumentation tests. The verifier still expected versionCode 6 / versionName 0.3.8 even though this feature intentionally advances the existing application to 7 / 0.3.9. The package was correctly reported as `com.locco.app.debug`; the failure was a stale verifier constant, not a Kotlin/Compose compilation error.

The debug verifier now reads exactly one `versionCode` and `versionName` from `android/app/build.gradle.kts`, rejects missing/ambiguous declarations, and compares the APK metadata against those values while retaining the fixed `com.locco.app.debug` identity check. The production workflow uses the same Gradle-derived version metadata while retaining the fixed `com.locco.app` package and pinned release-certificate fingerprint.

This prevents the debug and production verification gates from silently lagging a legitimate version increment. The corrected exact-head Android workflow must still pass unit tests and emulator instrumentation before the feature is considered automated-test accepted. Physical-device usability and in-place upgrade remain NOT RUN.


## CI verification correction — 2026-12-23

The corrected version checks in the 2026-12-10 candidate still failed on PR Android run #377. The exact job log showed that both shell `sed` expressions emitted the literal string `\\1` instead of the captured Gradle values. Rust ABI builds and Gradle `assembleDebug` succeeded; the APK verifier then rejected the correct `com.locco.app.debug`, versionCode 7, versionName 0.3.9 artifact. Unit and emulator instrumentation tests were skipped after this verifier failure.

The parser is now centralized in `scripts/lib/android-version.sh` and uses Bash's anchored regular-expression captures rather than a shell-escaped sed backreference. Both the debug APK verifier and protected production workflow call the same function. `scripts/tests/test_android_version.sh` covers the current 7 / 0.3.9 fixture, duplicate version declarations and a missing versionName. Android CI runs this regression test before building.

The correction is source-level only until the exact new PR head completes Android unit tests and emulator instrumentation. No release artifact or physical-device acceptance is claimed.
