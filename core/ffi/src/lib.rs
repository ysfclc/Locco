#![deny(unsafe_op_in_unsafe_fn)]

//! Versioned C ABI and Android JNI adapter. Domain and migration data live in
//! locco-kernel; this crate only translates the stable boundary.

use std::ffi::c_void;
use std::ptr;

use jni::objects::{JClass, JObjectArray, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;
use locco_kernel::capture::{
    ArtifactPayload, CaptureClassification, ClassificationMethod, ClassificationTarget,
    DocumentPayload, LinkPayload, MessagePayload, MoneyValue, NotePayload, OfferPayload,
    ReviewState,
};
use locco_kernel::records::RecordId;

const MAX_JNI_STRING_BYTES: usize = 65_536;
const MAX_JNI_PAYLOAD_FIELDS: usize = 40;
const MAX_JNI_PAYLOAD_BYTES: usize = 131_072;

#[no_mangle]
pub extern "C" fn locco_abi_version() -> u32 {
    locco_kernel::ABI_VERSION
}

#[no_mangle]
pub extern "C" fn locco_core_ping() -> i32 {
    locco_kernel::CORE_PING
}

#[no_mangle]
pub extern "C" fn locco_schema_version() -> u32 {
    locco_kernel::migrations::SCHEMA_VERSION
}

#[no_mangle]
pub extern "C" fn locco_migration_statement_count(version: u32) -> u32 {
    locco_kernel::migrations::migration_statement_count(version)
}

/// Returns UTF-8 byte length, or -1 when the migration statement does not exist.
#[no_mangle]
pub extern "C" fn locco_migration_statement_len(version: u32, index: u32) -> i64 {
    locco_kernel::migrations::migration_statement(version, index)
        .map(|statement| statement.len() as i64)
        .unwrap_or(-1)
}

/// Copies a statement into caller-owned memory. No NUL terminator is appended.
/// Stable return codes: 0 success, -1 unknown statement, -2 null output,
/// -3 output capacity too small.
///
/// # Safety
/// When the statement exists, output must point to capacity writable bytes.
#[no_mangle]
pub unsafe extern "C" fn locco_migration_statement_copy(
    version: u32,
    index: u32,
    output: *mut u8,
    capacity: usize,
) -> i32 {
    let Some(statement) = locco_kernel::migrations::migration_statement(version, index) else {
        return -1;
    };
    if output.is_null() {
        return -2;
    }
    if capacity < statement.len() {
        return -3;
    }
    // SAFETY: output is non-null and capacity was checked against the exact
    // number of bytes copied. The caller owns and guarantees this writable span.
    unsafe {
        ptr::copy_nonoverlapping(statement.as_ptr(), output, statement.len());
    }
    0
}

#[no_mangle]
pub extern "C" fn locco_buffer_free(_ptr: *mut u8, _len: usize) {
    // Reserved for future owned output buffers; migration SQL is copied into
    // caller-owned memory and does not cross the ABI as an allocated pointer.
}

fn parse_classification_method(value: &str) -> Result<ClassificationMethod, String> {
    match value {
        "explicit_user" => Ok(ClassificationMethod::ExplicitUser),
        "deterministic_rule" => Ok(ClassificationMethod::DeterministicRule),
        "structured_source" => Ok(ClassificationMethod::StructuredSource),
        "model_suggestion" => Ok(ClassificationMethod::ModelSuggestion),
        _ => Err("unknown classification method".to_owned()),
    }
}

fn parse_review_state(value: &str) -> Result<ReviewState, String> {
    match value {
        "needs_review" => Ok(ReviewState::NeedsReview),
        "confirmed" => Ok(ReviewState::Confirmed),
        "rejected" => Ok(ReviewState::Rejected),
        _ => Err("unknown classification review state".to_owned()),
    }
}

fn required_payload_field(
    fields: &[Option<String>],
    index: usize,
    name: &str,
) -> Result<String, String> {
    fields
        .get(index)
        .and_then(Option::as_ref)
        .filter(|value| !value.is_empty())
        .cloned()
        .ok_or_else(|| format!("{name} is required"))
}

fn optional_payload_field(
    fields: &[Option<String>],
    index: usize,
) -> Result<Option<String>, String> {
    fields
        .get(index)
        .cloned()
        .ok_or_else(|| "payload field list is incomplete".to_owned())
}

fn parse_optional_i64(value: Option<String>, field_name: &str) -> Result<Option<i64>, String> {
    value
        .map(|value| {
            value
                .parse::<i64>()
                .map_err(|_| format!("{field_name} must be an integer"))
        })
        .transpose()
}

fn validate_capture_classification_fields(
    evidence_id: &str,
    target_kind: Option<&str>,
    payload_fields: &[Option<String>],
    method: Option<&str>,
    confidence_basis_points: jint,
    review_state: &str,
    reason: Option<String>,
) -> Result<(), String> {
    let evidence_id = RecordId::parse(evidence_id.to_owned()).map_err(|error| error.to_string())?;
    let target = match target_kind {
        None => {
            if !payload_fields.is_empty() {
                return Err("unclassified capture cannot contain typed payload fields".to_owned());
            }
            None
        }
        Some("note") => {
            if payload_fields.len() != 2 {
                return Err("note payload requires [body, title]".to_owned());
            }
            let payload = NotePayload::new(
                required_payload_field(payload_fields, 0, "note body")?,
                optional_payload_field(payload_fields, 1)?,
            )
            .map_err(|error| error.to_string())?;
            Some(ClassificationTarget::Artifact(ArtifactPayload::Note(
                payload,
            )))
        }
        Some("link") => {
            if payload_fields.len() != 2 {
                return Err("link payload requires [url, title]".to_owned());
            }
            let payload = LinkPayload::new(
                required_payload_field(payload_fields, 0, "link URL")?,
                optional_payload_field(payload_fields, 1)?,
            )
            .map_err(|error| error.to_string())?;
            Some(ClassificationTarget::Artifact(ArtifactPayload::Link(
                payload,
            )))
        }
        Some("message") => {
            if payload_fields.len() < 3 {
                return Err(
                    "message payload requires [body, sender, conversation_id, participants…]"
                        .to_owned(),
                );
            }
            let participants = payload_fields[3..]
                .iter()
                .map(|value| {
                    value
                        .clone()
                        .filter(|value| !value.is_empty())
                        .ok_or_else(|| "message participant must be non-empty".to_owned())
                })
                .collect::<Result<Vec<_>, _>>()?;
            let payload = MessagePayload::new(
                required_payload_field(payload_fields, 0, "message body")?,
                optional_payload_field(payload_fields, 1)?,
                optional_payload_field(payload_fields, 2)?,
                participants,
            )
            .map_err(|error| error.to_string())?;
            Some(ClassificationTarget::Artifact(ArtifactPayload::Message(
                payload,
            )))
        }
        Some("document") => {
            if payload_fields.len() != 4 {
                return Err("document payload requires [file_name, mime_type, content_hash, extracted_text]".to_owned());
            }
            let payload = DocumentPayload::new(
                required_payload_field(payload_fields, 0, "document file name")?,
                required_payload_field(payload_fields, 1, "document MIME type")?,
                optional_payload_field(payload_fields, 2)?,
                optional_payload_field(payload_fields, 3)?,
            )
            .map_err(|error| error.to_string())?;
            Some(ClassificationTarget::Artifact(ArtifactPayload::Document(
                payload,
            )))
        }
        Some("offer") => {
            if payload_fields.len() < 7 {
                return Err("offer payload requires [issuer, description, amount_minor, currency, valid_from, valid_until, terms, supporting_evidence…]".to_owned());
            }
            let amount_minor = parse_optional_i64(
                optional_payload_field(payload_fields, 2)?,
                "offer amount_minor",
            )?;
            let currency = optional_payload_field(payload_fields, 3)?;
            let value = match (amount_minor, currency) {
                (None, None) => None,
                (Some(amount), Some(currency)) => {
                    Some(MoneyValue::new(amount, currency).map_err(|error| error.to_string())?)
                }
                _ => {
                    return Err(
                        "offer amount_minor and currency must be supplied together".to_owned()
                    )
                }
            };
            let valid_from =
                parse_optional_i64(optional_payload_field(payload_fields, 4)?, "valid_from")?;
            let valid_until =
                parse_optional_i64(optional_payload_field(payload_fields, 5)?, "valid_until")?;
            let mut evidence_ids = vec![evidence_id.clone()];
            for value in &payload_fields[7..] {
                let value = value
                    .as_ref()
                    .filter(|value| !value.is_empty())
                    .ok_or_else(|| "supporting evidence ID must be non-empty".to_owned())?;
                evidence_ids
                    .push(RecordId::parse(value.clone()).map_err(|error| error.to_string())?);
            }
            let payload = OfferPayload::new(
                required_payload_field(payload_fields, 0, "offer issuer")?,
                required_payload_field(payload_fields, 1, "offer description")?,
                evidence_ids,
                value,
                valid_from,
                valid_until,
                optional_payload_field(payload_fields, 6)?,
            )
            .map_err(|error| error.to_string())?;
            Some(ClassificationTarget::Offer(payload))
        }
        Some(_) => return Err("unknown capture target kind".to_owned()),
    };

    let method = method.map(parse_classification_method).transpose()?;
    let confidence = match confidence_basis_points {
        -1 => None,
        value if (0..=10_000).contains(&value) => Some(value as u16),
        _ => {
            return Err("confidence must be -1 (not applicable) or 0–10000 basis points".to_owned())
        }
    };
    let review_state = parse_review_state(review_state)?;
    CaptureClassification::new(
        evidence_id,
        target,
        method,
        confidence,
        review_state,
        reason,
    )
    .map(|_| ())
    .map_err(|error| error.to_string())
}

fn validate_jni_string_size(value: &str) -> Result<(), String> {
    if value.len() > MAX_JNI_STRING_BYTES {
        return Err("JNI string exceeds the 64 KiB boundary limit".to_owned());
    }
    Ok(())
}

fn validate_payload_field_count(count: usize) -> Result<(), String> {
    if count > MAX_JNI_PAYLOAD_FIELDS {
        return Err("payload field array exceeds the 40-field boundary limit".to_owned());
    }
    Ok(())
}

fn add_payload_bytes(total: usize, field_bytes: usize) -> Result<usize, String> {
    total
        .checked_add(field_bytes)
        .filter(|value| *value <= MAX_JNI_PAYLOAD_BYTES)
        .ok_or_else(|| "payload field data exceeds the 128 KiB boundary limit".to_owned())
}

fn read_jni_string(env: &mut JNIEnv<'_>, value: &JString<'_>) -> Result<String, String> {
    let value: String = env
        .get_string(value)
        .map(|value| value.into())
        .map_err(|error| format!("could not read Java string: {error}"))?;
    validate_jni_string_size(&value)?;
    Ok(value)
}

fn read_optional_jni_string(
    env: &mut JNIEnv<'_>,
    value: &JString<'_>,
) -> Result<Option<String>, String> {
    if value.as_raw().is_null() {
        Ok(None)
    } else {
        read_jni_string(env, value).map(Some)
    }
}

fn read_payload_fields(
    env: &mut JNIEnv<'_>,
    values: &JObjectArray<'_>,
) -> Result<Vec<Option<String>>, String> {
    if values.as_raw().is_null() {
        return Ok(Vec::new());
    }
    let length = env
        .get_array_length(values)
        .map_err(|error| format!("could not read payload field count: {error}"))?;
    validate_payload_field_count(length as usize)?;
    let mut total_bytes = 0_usize;
    let mut fields = Vec::with_capacity(length as usize);
    for index in 0..length {
        let value = env
            .get_object_array_element(values, index)
            .map_err(|error| format!("could not read payload field {index}: {error}"))?;
        if value.is_null() {
            fields.push(None);
        } else {
            let value = JString::from(value);
            let value = read_jni_string(env, &value)?;
            total_bytes = add_payload_bytes(total_bytes, value.len())?;
            fields.push(Some(value));
        }
    }
    Ok(fields)
}

#[no_mangle]
pub extern "system" fn Java_com_locco_app_NativeBridge_nativeValidateCaptureClassification(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    evidence_id: JString<'_>,
    target_kind: JString<'_>,
    payload_fields: JObjectArray<'_>,
    method: JString<'_>,
    confidence_basis_points: jint,
    review_state: JString<'_>,
    reason: JString<'_>,
) -> jstring {
    let result = (|| {
        let evidence_id = read_jni_string(&mut env, &evidence_id)?;
        let target_kind = read_optional_jni_string(&mut env, &target_kind)?;
        let payload_fields = read_payload_fields(&mut env, &payload_fields)?;
        let method = read_optional_jni_string(&mut env, &method)?;
        let review_state = read_jni_string(&mut env, &review_state)?;
        let reason = read_optional_jni_string(&mut env, &reason)?;
        validate_capture_classification_fields(
            &evidence_id,
            target_kind.as_deref(),
            &payload_fields,
            method.as_deref(),
            confidence_basis_points,
            &review_state,
            reason,
        )
    })();
    let message = result.err().unwrap_or_default();
    env.new_string(message)
        .map(|value| value.into_raw())
        .unwrap_or(ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_locco_app_NativeBridge_nativeAbiVersion(
    _env: *mut c_void,
    _class: *mut c_void,
) -> i32 {
    locco_abi_version() as i32
}

#[no_mangle]
pub extern "system" fn Java_com_locco_app_NativeBridge_nativePing(
    _env: *mut c_void,
    _class: *mut c_void,
) -> i32 {
    locco_core_ping()
}

#[no_mangle]
pub extern "system" fn Java_com_locco_app_NativeBridge_nativeSchemaVersion(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
) -> jint {
    locco_schema_version() as jint
}

#[no_mangle]
pub extern "system" fn Java_com_locco_app_NativeBridge_nativeMigrationStatementCount(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
    version: jint,
) -> jint {
    if version < 0 {
        return 0;
    }
    locco_migration_statement_count(version as u32) as jint
}

#[no_mangle]
pub extern "system" fn Java_com_locco_app_NativeBridge_nativeMigrationStatement(
    env: JNIEnv<'_>,
    _class: JClass<'_>,
    version: jint,
    index: jint,
) -> jstring {
    if version < 0 || index < 0 {
        return ptr::null_mut();
    }
    match locco_kernel::migrations::migration_statement(version as u32, index as u32) {
        Some(statement) => env
            .new_string(statement)
            .map(|value| value.into_raw())
            .unwrap_or(ptr::null_mut()),
        None => ptr::null_mut(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn jni_input_bounds_are_checked_before_large_allocations() {
        assert!(validate_jni_string_size(&"x".repeat(MAX_JNI_STRING_BYTES)).is_ok());
        assert!(validate_jni_string_size(&"x".repeat(MAX_JNI_STRING_BYTES + 1)).is_err());
        assert!(validate_payload_field_count(MAX_JNI_PAYLOAD_FIELDS).is_ok());
        assert!(validate_payload_field_count(MAX_JNI_PAYLOAD_FIELDS + 1).is_err());
        assert_eq!(add_payload_bytes(10, 20).unwrap(), 30);
        assert!(add_payload_bytes(MAX_JNI_PAYLOAD_BYTES, 1).is_err());
        assert!(add_payload_bytes(usize::MAX, 1).is_err());
    }

    #[test]
    fn ffi_accepts_explicit_note_and_unclassified_review_without_coercion() {
        assert!(validate_capture_classification_fields(
            "evidence-note",
            Some("note"),
            &[Some("A real note body".to_owned()), None],
            Some("explicit_user"),
            -1,
            "confirmed",
            None,
        )
        .is_ok());

        assert!(validate_capture_classification_fields(
            "evidence-share",
            None,
            &[],
            None,
            -1,
            "needs_review",
            Some("Shared text has no reliable semantic type.".to_owned()),
        )
        .is_ok());
    }

    #[test]
    fn ffi_rejects_invalid_link_and_unknown_target_kind() {
        assert!(validate_capture_classification_fields(
            "evidence-link",
            Some("link"),
            &[Some("file:///etc/passwd".to_owned()), None],
            Some("explicit_user"),
            -1,
            "confirmed",
            None,
        )
        .is_err());

        assert!(validate_capture_classification_fields(
            "evidence-unknown",
            Some("generic"),
            &[],
            Some("explicit_user"),
            -1,
            "confirmed",
            None,
        )
        .is_err());

        // The FFI contract represents unclassified as a null discriminator only.
        assert!(validate_capture_classification_fields(
            "evidence-unclassified-alias",
            Some("unclassified"),
            &[],
            None,
            -1,
            "needs_review",
            Some("No reliable semantic type was provided.".to_owned()),
        )
        .is_err());
    }

    #[test]
    fn ffi_requires_user_confirmation_for_offer_and_valid_money_pair() {
        let offer_fields = vec![
            Some("Provider".to_owned()),
            Some("A bounded offer description".to_owned()),
            Some("1299".to_owned()),
            Some("PLN".to_owned()),
            None,
            None,
            None,
        ];
        assert!(validate_capture_classification_fields(
            "evidence-offer",
            Some("offer"),
            &offer_fields,
            Some("model_suggestion"),
            9200,
            "needs_review",
            Some("Candidate requires explicit user confirmation.".to_owned()),
        )
        .is_ok());

        assert!(validate_capture_classification_fields(
            "evidence-offer",
            Some("offer"),
            &offer_fields,
            Some("model_suggestion"),
            9200,
            "confirmed",
            None,
        )
        .is_err());

        let mut incomplete_money = offer_fields;
        incomplete_money[3] = None;
        assert!(validate_capture_classification_fields(
            "evidence-offer",
            Some("offer"),
            &incomplete_money,
            Some("explicit_user"),
            -1,
            "confirmed",
            None,
        )
        .is_err());
    }

    #[test]
    fn ffi_validates_message_participants_and_document_payload() {
        assert!(validate_capture_classification_fields(
            "evidence-message",
            Some("message"),
            &[
                Some("A message body".to_owned()),
                Some("Sender".to_owned()),
                None,
                Some("Participant".to_owned()),
            ],
            Some("explicit_user"),
            -1,
            "confirmed",
            None,
        )
        .is_ok());

        assert!(validate_capture_classification_fields(
            "evidence-document",
            Some("document"),
            &[
                Some("report.pdf".to_owned()),
                Some("application/pdf".to_owned()),
                Some("a".repeat(64)),
                None,
            ],
            Some("explicit_user"),
            -1,
            "confirmed",
            None,
        )
        .is_ok());
    }

    #[test]
    fn c_abi_exposes_versioned_migrations() {
        assert_eq!(locco_abi_version(), 2);
        assert_eq!(locco_schema_version(), 9);
        assert!(locco_migration_statement_count(1) > 0);
        assert!(locco_migration_statement_count(2) > 0);
        assert!(locco_migration_statement_count(3) > 0);
        assert!(locco_migration_statement_count(4) > 0);
        assert!(locco_migration_statement_count(5) > 0);
        assert!(locco_migration_statement_count(6) > 0);
        assert!(locco_migration_statement_count(7) > 0);
        assert!(locco_migration_statement_count(8) > 0);
        assert!(locco_migration_statement_count(9) > 0);
        assert_eq!(locco_migration_statement_count(10), 0);
    }

    #[test]
    fn c_abi_copies_sql_into_caller_owned_memory() {
        let mut output = vec![0_u8; 128];
        let sql = locco_kernel::migrations::migration_statement(9, 0).unwrap();
        output.resize(sql.len(), 0);
        assert_eq!(locco_migration_statement_len(9, 0), sql.len() as i64);
        // SAFETY: output is a writable Vec whose length equals the required SQL byte length.
        unsafe {
            assert_eq!(
                locco_migration_statement_copy(9, 0, output.as_mut_ptr(), output.len()),
                0
            );
            assert_eq!(output, sql.as_bytes());
            assert_eq!(
                locco_migration_statement_copy(10, 0, output.as_mut_ptr(), output.len()),
                -1
            );
            assert_eq!(
                locco_migration_statement_copy(8, 0, output.as_mut_ptr(), 1),
                -3
            );
            assert_eq!(
                locco_migration_statement_copy(8, 0, ptr::null_mut(), output.len()),
                -2
            );
        }
    }
}
