# Typed capture validation and persistence contract

**Status:** Implemented on main. The PR references below are historical implementation notes; current Compose capture/review integration is on main. Physical-device and independent security acceptance remain separate gates.  
**Date:** 2026-12-05  
**Related:** LOC-0025, ADR-0015, ADR-0016

## Purpose

Android must not duplicate Locco's semantic validation rules. Before a typed classification can be persisted, Kotlin sends the structured fields to `NativeBridge.nativeValidateCaptureClassification`. Rust constructs the actual typed payload using the domain constructors and validates the classification envelope.

PR #30 adds the Kotlin typed model and SQLCipher persistence adapter. The adapter validates with Rust before writes, atomically persists source/evidence/classification/supporting evidence, appends corrections as revisions, and revalidates stored payloads on read.

This boundary validates and persists explicit interpretations. It does not infer intent or grant a model authority.

## JNI call

Arguments, in order:

1. `evidenceId`: required primary evidence record ID.
2. `targetKind`: `note`, `link`, `message`, `document`, `offer`, or null for unclassified.
3. `payloadFields`: nullable-string array using the type-specific field order below.
4. `method`: `explicit_user`, `deterministic_rule`, `structured_source`, `model_suggestion`, or null for unclassified.
5. `confidenceBasisPoints`: -1 means absent; otherwise 0–10,000.
6. `reviewState`: `needs_review`, `confirmed`, or `rejected`.
7. `reason`: optional reason; required by Rust for unclassified, review-needed and rejected states.

The native method returns an empty string only on success. A non-empty string is a human-readable validation error. A null JNI response is treated as validator failure and must fail closed.

The JNI boundary rejects:
- individual strings over 65,536 UTF-8 bytes;
- payload arrays over 40 fields;
- aggregate payload-field data over 131,072 UTF-8 bytes.

These limits are checked before allocating the full field vector. Unclassified is represented only by a null target discriminator; the literal string `unclassified` is rejected.

## Payload field order

Null means absent for optional fields. Empty strings are not a substitute for null and are validated as actual input.

| Target | Ordered fields |
|---|---|
| Note | `[body, title]` |
| Link | `[url, title]` |
| Message | `[body, sender, conversation_id, participant_1, …]` |
| Document | `[file_name, mime_type, content_hash, extracted_text]` |
| Offer | `[issuer, description, amount_minor, currency, valid_from, valid_until, terms, supporting_evidence_id_1, …]` |
| Unclassified | empty array |

For offers, `amount_minor` and `currency` must either both be present or both be absent. The primary evidence ID is always added by Rust to the offer's evidence set; any remaining IDs in the payload array are supporting evidence references.

## Authority and safety

- The Rust kernel is the only semantic validator.
- An offer still requires `explicit_user` to reach `confirmed`.
- Model suggestions cannot self-confirm.
- Unclassified has no target, payload, method or confidence and must remain review-needed with a reason.
- The caller persists the exact same typed values it submitted for validation; it must not validate one payload and store a different one.
- The persistence adapter writes classification and supporting evidence links in one SQLCipher transaction.
- Corrections append a new revision; existing interpretation history is not overwritten.
- Stored records are revalidated by Rust before being returned from the Kotlin adapter.
- No automatic classifier is introduced by this boundary.

## Compose integration and remaining limitations

PR #32 wires the current Compose capture/share caller to the typed persistence adapter:
- shared text defaults to targetless Unclassified / needs-review;
- the user can explicitly choose Note or Link;
- explicit choices are validated by Rust and persisted through the SQLCipher adapter;
- the Review tab displays the latest pending interpretation with original evidence and source provenance;
- Note/Link review decisions append a new explicit-user revision and require the expected current revision, so stale review actions fail closed.

This integration does not add an automatic classifier, an Offer capture UI, or model authority. Message is an explicit Capture composer choice with an optional sender field. Document is exposed when an original shared file is present; its extracted text and original file fingerprint are persisted through the typed document path. The broader Home/Library/Activity redesign, independent review, physical-device verification and reproduction of the reported installed-APK behavior remain pending. The universal-offer issue is not claimed fixed.

## Current-main status — 2026-12-07

Main at cb28bdcbca35bdc407b7284c3949385b448a4dec includes the typed Rust validation boundary, Kotlin persistence adapter, SQLCipher append-only classification revisions and Compose capture/review integration. The current UI exposes Note, Link, Unclassified and the existing Message/Document pathways as supported by their typed contracts; no automatic classifier or model authority is introduced.

The universal-Offer report remains unverified against the exact installed APK/input. Physical Redmi verification and independent security review are NOT RUN. Do not treat the original PR #29/#30 status wording above as current branch status.
