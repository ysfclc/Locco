# Typed capture validation FFI contract

**Status:** Implemented in draft PR #29; pending CI and review  
**Date:** 2026-12-04  
**Related:** LOC-0025, ADR-0015, ADR-0016

## Purpose

Android must not duplicate Locco's semantic validation rules. Before a typed classification can be persisted, Kotlin sends the structured fields to the Rust kernel through `NativeBridge.nativeValidateCaptureClassification`. Rust constructs the actual typed payload using the domain constructors and validates the classification envelope.

This boundary validates data; it does not persist data, infer intent, or grant an interpretation authority.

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

The JNI boundary rejects any individual string over 65,536 UTF-8 bytes, payload arrays over 40 fields, and aggregate payload-field data over 131,072 UTF-8 bytes before allocating the full field vector. Unclassified is represented only by a null target discriminator; the literal string `unclassified` is rejected.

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
- Unclassified has no target, payload, method or confidence.
- The caller must persist the exact same typed values it submitted for validation; it must not validate one payload and store a different one.
- The persistence adapter must write the classification and supporting evidence links in one transaction.
- No classification is written by this JNI call.
- No automatic classifier is introduced by this boundary.

## Known limitation

The JNI validator is a validation boundary only. The Kotlin classification record model, SQLCipher write/read adapter, atomic evidence linking and review UI are separate dependent work. Do not write to schema v9 directly from Compose until that adapter is available.
