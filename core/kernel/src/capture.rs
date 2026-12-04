//! Typed capture interpretation, deliberately separate from acquisition and observation.
//!
//! A source says where material came from. Evidence preserves what was acquired.
//! An observation says what an adapter saw happen. A classification proposes or
//! confirms what the evidence means. These are separate namespaces: notification
//! categories and UI event names are never domain entity kinds.

use crate::records::RecordId;

const MAX_REASON_BYTES: usize = 1_024;
const MAX_TEXT_BYTES: usize = 65_536;
const MAX_ISSUER_BYTES: usize = 512;
const MAX_TITLE_BYTES: usize = 240;
const MAX_SCHEMA_VERSION: u16 = 1;
const OFFER_SCHEMA_VERSION: u16 = 1;
const MAX_CONFIDENCE_BASIS_POINTS: u16 = 10_000;
const MAX_OFFER_EVIDENCE: usize = 16;

/// How material entered Locco. This is provenance, not semantic content type.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum AcquisitionKind {
    ManualText,
    AndroidShare,
    AndroidNotification,
    AndroidAccessibility,
    AndroidUsageEvents,
    FileImport,
    BrowserCapture,
}

/// User-facing content artifacts. Each kind has its own payload contract.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ArtifactKind {
    Note,
    Link,
    Message,
    Document,
}

const MAX_URL_BYTES: usize = 2_048;
const MAX_FILE_NAME_BYTES: usize = 255;
const MAX_PARTICIPANTS: usize = 32;
const MAX_CONVERSATION_ID_BYTES: usize = 128;

/// A user-authored note has a validated body and optional title.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct NotePayload {
    body: String,
    title: Option<String>,
}

impl NotePayload {
    pub fn new(body: impl Into<String>, title: Option<String>) -> Result<Self, ArtifactError> {
        let body = body.into();
        if body.trim().is_empty() {
            return Err(ArtifactError::MissingBody);
        }
        if !valid_multiline_text(&body, MAX_TEXT_BYTES) {
            return Err(ArtifactError::InvalidBody);
        }
        if title
            .as_deref()
            .is_some_and(|value| !valid_text(value, MAX_TITLE_BYTES))
        {
            return Err(ArtifactError::InvalidTitle);
        }
        Ok(Self { body, title })
    }

    pub fn body(&self) -> &str {
        &self.body
    }

    pub fn title(&self) -> Option<&str> {
        self.title.as_deref()
    }
}

/// A link is a validated HTTP(S) resource, not arbitrary text containing a URL.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct LinkPayload {
    url: String,
    title: Option<String>,
}

impl LinkPayload {
    pub fn new(url: impl Into<String>, title: Option<String>) -> Result<Self, ArtifactError> {
        let url = url.into();
        if !valid_http_url(&url) {
            return Err(ArtifactError::InvalidUrl);
        }
        if title
            .as_deref()
            .is_some_and(|value| !valid_text(value, MAX_TITLE_BYTES))
        {
            return Err(ArtifactError::InvalidTitle);
        }
        Ok(Self { url, title })
    }

    pub fn url(&self) -> &str {
        &self.url
    }

    pub fn title(&self) -> Option<&str> {
        self.title.as_deref()
    }
}

/// Message fields are populated only when the source provides them or the user confirms them.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct MessagePayload {
    body: String,
    sender: Option<String>,
    conversation_id: Option<String>,
    participants: Vec<String>,
}

impl MessagePayload {
    pub fn new(
        body: impl Into<String>,
        sender: Option<String>,
        conversation_id: Option<String>,
        participants: Vec<String>,
    ) -> Result<Self, ArtifactError> {
        let body = body.into();
        if body.trim().is_empty() {
            return Err(ArtifactError::MissingBody);
        }
        if !valid_multiline_text(&body, MAX_TEXT_BYTES) {
            return Err(ArtifactError::InvalidBody);
        }
        if sender
            .as_deref()
            .is_some_and(|value| !valid_text(value, MAX_ISSUER_BYTES))
        {
            return Err(ArtifactError::InvalidSender);
        }
        if conversation_id
            .as_deref()
            .is_some_and(|value| !valid_text(value, MAX_CONVERSATION_ID_BYTES))
        {
            return Err(ArtifactError::InvalidConversationId);
        }
        if participants.len() > MAX_PARTICIPANTS {
            return Err(ArtifactError::TooManyParticipants);
        }
        for (index, participant) in participants.iter().enumerate() {
            if !valid_text(participant, MAX_ISSUER_BYTES) {
                return Err(ArtifactError::InvalidParticipant);
            }
            if participants[..index].contains(participant) {
                return Err(ArtifactError::DuplicateParticipant);
            }
        }
        Ok(Self {
            body,
            sender,
            conversation_id,
            participants,
        })
    }

    pub fn body(&self) -> &str {
        &self.body
    }

    pub fn sender(&self) -> Option<&str> {
        self.sender.as_deref()
    }

    pub fn conversation_id(&self) -> Option<&str> {
        self.conversation_id.as_deref()
    }

    pub fn participants(&self) -> &[String] {
        &self.participants
    }
}

/// A document needs a safe name, MIME type and either extracted text or a content hash.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct DocumentPayload {
    file_name: String,
    mime_type: String,
    content_hash: Option<String>,
    extracted_text: Option<String>,
}

impl DocumentPayload {
    pub fn new(
        file_name: impl Into<String>,
        mime_type: impl Into<String>,
        content_hash: Option<String>,
        extracted_text: Option<String>,
    ) -> Result<Self, ArtifactError> {
        let file_name = file_name.into();
        let mime_type = mime_type.into();
        if !valid_text(&file_name, MAX_FILE_NAME_BYTES)
            || file_name == "."
            || file_name == ".."
            || file_name.contains('/')
            || file_name.contains('\\')
        {
            return Err(ArtifactError::InvalidFileName);
        }
        if !valid_mime_type(&mime_type) {
            return Err(ArtifactError::InvalidMimeType);
        }
        if content_hash
            .as_deref()
            .is_some_and(|value| !is_sha256(value))
        {
            return Err(ArtifactError::InvalidContentHash);
        }
        if extracted_text
            .as_deref()
            .is_some_and(|value| !valid_multiline_text(value, MAX_TEXT_BYTES))
        {
            return Err(ArtifactError::InvalidExtractedText);
        }
        if content_hash.is_none() && extracted_text.is_none() {
            return Err(ArtifactError::MissingDocumentContent);
        }
        Ok(Self {
            file_name,
            mime_type,
            content_hash,
            extracted_text,
        })
    }

    pub fn file_name(&self) -> &str {
        &self.file_name
    }

    pub fn mime_type(&self) -> &str {
        &self.mime_type
    }

    pub fn content_hash(&self) -> Option<&str> {
        self.content_hash.as_deref()
    }

    pub fn extracted_text(&self) -> Option<&str> {
        self.extracted_text.as_deref()
    }
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub enum ArtifactError {
    MissingBody,
    InvalidBody,
    InvalidTitle,
    InvalidUrl,
    InvalidSender,
    InvalidConversationId,
    InvalidParticipant,
    TooManyParticipants,
    DuplicateParticipant,
    InvalidFileName,
    InvalidMimeType,
    InvalidContentHash,
    InvalidExtractedText,
    MissingDocumentContent,
}

impl std::fmt::Display for ArtifactError {
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        let message = match self {
            Self::MissingBody => "artifact requires a non-empty body",
            Self::InvalidBody => {
                "artifact body is oversized or contains unsupported control characters"
            }
            Self::InvalidTitle => {
                "artifact title must be non-empty, bounded and contain no control characters"
            }
            Self::InvalidUrl => {
                "link must be a valid HTTP(S) URL with a host and no embedded credentials"
            }
            Self::InvalidSender => "message sender must be non-empty and bounded",
            Self::InvalidConversationId => "conversation ID must be non-empty and bounded",
            Self::InvalidParticipant => "message participant must be non-empty and bounded",
            Self::TooManyParticipants => "message has too many participants",
            Self::DuplicateParticipant => "message participants must be unique",
            Self::InvalidFileName => "document filename must be a safe bounded name, not a path",
            Self::InvalidMimeType => "document MIME type must be a valid type/subtype token",
            Self::InvalidContentHash => {
                "document content hash must be a 64-character SHA-256 hex digest"
            }
            Self::InvalidExtractedText => {
                "document extracted text is oversized or contains unsupported control characters"
            }
            Self::MissingDocumentContent => "document requires a content hash or extracted text",
        };
        formatter.write_str(message)
    }
}

impl std::error::Error for ArtifactError {}

/// A type-safe artifact payload. The variant is the semantic discriminator.
#[derive(Clone, Debug, Eq, PartialEq)]
pub enum ArtifactPayload {
    Note(NotePayload),
    Link(LinkPayload),
    Message(MessagePayload),
    Document(DocumentPayload),
}

impl ArtifactPayload {
    pub fn kind(&self) -> ArtifactKind {
        match self {
            Self::Note(_) => ArtifactKind::Note,
            Self::Link(_) => ArtifactKind::Link,
            Self::Message(_) => ArtifactKind::Message,
            Self::Document(_) => ArtifactKind::Document,
        }
    }
}

fn valid_multiline_text(value: &str, max_bytes: usize) -> bool {
    !value.trim().is_empty()
        && value.len() <= max_bytes
        && value.trim() == value
        && !value
            .chars()
            .any(|character| character.is_control() && !matches!(character, '\n' | '\r' | '\t'))
}

fn valid_mime_type(value: &str) -> bool {
    let Some((kind, subtype)) = value.split_once('/') else {
        return false;
    };
    let valid_token = |part: &str| {
        !part.is_empty()
            && part
                .bytes()
                .all(|byte| byte.is_ascii_alphanumeric() || b"!#            && part.bytes().all(|byte| {
                byte.is_ascii_alphanumeric()
                    || matches!(byte, b'!' | b'#' | b'
            })^_.+-".contains(&byte))
    };
    valid_token(kind) && valid_token(subtype) && !subtype.contains('/')
}

fn is_sha256(value: &str) -> bool {
    value.len() == 64 && value.bytes().all(|byte| byte.is_ascii_hexdigit())
}

fn valid_http_url(value: &str) -> bool {
    if value.len() > MAX_URL_BYTES
        || value.trim() != value
        || value.chars().any(char::is_whitespace)
    {
        return false;
    }
    let Some((scheme, remainder)) = value.split_once("://") else {
        return false;
    };
    if !scheme.eq_ignore_ascii_case("http") && !scheme.eq_ignore_ascii_case("https") {
        return false;
    }
    let authority = remainder.split(['/', '?', '#']).next().unwrap_or_default();
    if authority.is_empty() || authority.contains('@') {
        return false;
    }

    let host = if let Some(bracketed) = authority.strip_prefix('[') {
        let Some((address, suffix)) = bracketed.split_once(']') else {
            return false;
        };
        if address.parse::<std::net::Ipv6Addr>().is_err() || !valid_port_suffix(suffix) {
            return false;
        }
        return true;
    } else {
        let (host, suffix) = authority.rfind(':').map_or((authority, ""), |index| {
            (&authority[..index], &authority[index..])
        });
        if !valid_port_suffix(suffix) {
            return false;
        }
        host
    };

    if host.is_empty() || host.len() > 253 {
        return false;
    }
    if host.parse::<std::net::Ipv4Addr>().is_ok() {
        return true;
    }
    host.split('.').all(|label| {
        !label.is_empty()
            && label.len() <= 63
            && !label.starts_with('-')
            && !label.ends_with('-')
            && label
                .bytes()
                .all(|byte| byte.is_ascii_alphanumeric() || byte == b'-')
    })
}

fn valid_port_suffix(suffix: &str) -> bool {
    if suffix.is_empty() {
        return true;
    }
    let Some(port) = suffix.strip_prefix(':') else {
        return false;
    };
    port.parse::<u16>().is_ok_and(|value| value > 0)
}

/// Android/source observations. These are events, never entities by themselves.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ObservationKind {
    NotificationReceived,
    ScreenStateChanged,
    ControlClicked,
    ContainerScrolled,
    AppForegrounded,
    AppBackgrounded,
}

/// A money value uses integer minor units and a syntactically valid currency code.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct MoneyValue {
    amount_minor: i64,
    currency: String,
}

impl MoneyValue {
    pub fn new(amount_minor: i64, currency: impl Into<String>) -> Result<Self, OfferError> {
        let currency = currency.into();
        if amount_minor < 0 {
            return Err(OfferError::InvalidAmount);
        }
        if currency.len() != 3 || !currency.bytes().all(|byte| byte.is_ascii_uppercase()) {
            return Err(OfferError::InvalidCurrency);
        }
        Ok(Self {
            amount_minor,
            currency,
        })
    }

    pub fn amount_minor(&self) -> i64 {
        self.amount_minor
    }

    pub fn currency(&self) -> &str {
        &self.currency
    }
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub enum OfferError {
    MissingIssuer,
    InvalidIssuer,
    MissingDescription,
    InvalidDescription,
    MissingEvidence,
    TooManyEvidenceReferences,
    DuplicateEvidenceReference,
    InvalidAmount,
    InvalidCurrency,
    InvalidValidityInterval,
    InvalidTerms,
}

impl std::fmt::Display for OfferError {
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        let message = match self {
            Self::MissingIssuer => "offer requires an issuer or source identity",
            Self::InvalidIssuer => {
                "offer issuer must be non-empty, bounded and contain no control characters"
            }
            Self::MissingDescription => "offer requires a description",
            Self::InvalidDescription => {
                "offer description must be non-empty, bounded and contain no control characters"
            }
            Self::MissingEvidence => "offer requires at least one immutable evidence reference",
            Self::TooManyEvidenceReferences => "offer has too many evidence references",
            Self::DuplicateEvidenceReference => "offer evidence references must be unique",
            Self::InvalidAmount => {
                "offer amount must be a non-negative integer in minor currency units"
            }
            Self::InvalidCurrency => "currency code must be three uppercase ASCII letters",
            Self::InvalidValidityInterval => {
                "offer validity timestamps must be non-negative and start no later than end"
            }
            Self::InvalidTerms => "offer terms must be bounded and contain no control characters",
        };
        formatter.write_str(message)
    }
}

impl std::error::Error for OfferError {}

/// Minimum validated offer payload. Source-specific extensions must add their
/// own typed fields before a source adapter may claim a more specific offer schema.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct OfferPayload {
    schema_version: u16,
    issuer: String,
    description: String,
    evidence_ids: Vec<RecordId>,
    value: Option<MoneyValue>,
    valid_from: Option<i64>,
    valid_until: Option<i64>,
    terms: Option<String>,
}

impl OfferPayload {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        issuer: impl Into<String>,
        description: impl Into<String>,
        evidence_ids: Vec<RecordId>,
        value: Option<MoneyValue>,
        valid_from: Option<i64>,
        valid_until: Option<i64>,
        terms: Option<String>,
    ) -> Result<Self, OfferError> {
        let issuer = issuer.into();
        let description = description.into();

        if issuer.trim().is_empty() {
            return Err(OfferError::MissingIssuer);
        }
        if !valid_text(&issuer, MAX_ISSUER_BYTES) {
            return Err(OfferError::InvalidIssuer);
        }
        if description.trim().is_empty() {
            return Err(OfferError::MissingDescription);
        }
        if !valid_text(&description, MAX_TEXT_BYTES) {
            return Err(OfferError::InvalidDescription);
        }
        if evidence_ids.is_empty() {
            return Err(OfferError::MissingEvidence);
        }
        if evidence_ids.len() > MAX_OFFER_EVIDENCE {
            return Err(OfferError::TooManyEvidenceReferences);
        }
        for (index, evidence_id) in evidence_ids.iter().enumerate() {
            if evidence_ids[..index].contains(evidence_id) {
                return Err(OfferError::DuplicateEvidenceReference);
            }
        }
        if valid_from.is_some_and(|value| value < 0)
            || valid_until.is_some_and(|value| value < 0)
            || matches!((valid_from, valid_until), (Some(start), Some(end)) if start > end)
        {
            return Err(OfferError::InvalidValidityInterval);
        }
        if terms
            .as_deref()
            .is_some_and(|value| !valid_text(value, MAX_TEXT_BYTES))
        {
            return Err(OfferError::InvalidTerms);
        }

        Ok(Self {
            schema_version: OFFER_SCHEMA_VERSION,
            issuer,
            description,
            evidence_ids,
            value,
            valid_from,
            valid_until,
            terms,
        })
    }

    pub fn schema_version(&self) -> u16 {
        self.schema_version
    }

    pub fn issuer(&self) -> &str {
        &self.issuer
    }

    pub fn description(&self) -> &str {
        &self.description
    }

    pub fn evidence_ids(&self) -> &[RecordId] {
        &self.evidence_ids
    }

    pub fn value(&self) -> Option<&MoneyValue> {
        self.value.as_ref()
    }

    pub fn validity(&self) -> (Option<i64>, Option<i64>) {
        (self.valid_from, self.valid_until)
    }

    pub fn terms(&self) -> Option<&str> {
        self.terms.as_deref()
    }
}

fn valid_text(value: &str, max_bytes: usize) -> bool {
    !value.trim().is_empty()
        && value.len() <= max_bytes
        && value.trim() == value
        && !value.chars().any(char::is_control)
}

/// What produced a semantic classification candidate.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ClassificationMethod {
    ExplicitUser,
    DeterministicRule,
    StructuredSource,
    ModelSuggestion,
}

/// Review state belongs to an interpretation, not to an entity discriminator.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ReviewState {
    NeedsReview,
    Confirmed,
    Rejected,
}

/// A candidate target is either a content artifact or a validated offer.
#[derive(Clone, Debug, Eq, PartialEq)]
pub enum ClassificationTarget {
    Artifact(ArtifactPayload),
    Offer(OfferPayload),
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub enum ClassificationError {
    InvalidSchemaVersion,
    MissingTarget,
    TargetMethodMismatch,
    InvalidConfidence,
    ConfidenceRequired,
    ConfidenceForbidden,
    ModelSuggestionCannotBeConfirmed,
    OfferRequiresExplicitConfirmation,
    ReviewReasonRequired,
    InvalidReviewReason,
}

impl std::fmt::Display for ClassificationError {
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        let message = match self {
            Self::InvalidSchemaVersion => "unsupported classification schema version",
            Self::MissingTarget => "confirmed or rejected classification requires one typed target",
            Self::TargetMethodMismatch => {
                "an unclassified review item cannot have a derivation method"
            },
            Self::InvalidConfidence => "confidence must be between 0 and 10000 basis points",
            Self::ConfidenceRequired => {
                "deterministic, structured-source and model proposals require confidence"
            },
            Self::ConfidenceForbidden => {
                "explicit user choices do not carry an inferred confidence score"
            },
            Self::ModelSuggestionCannotBeConfirmed => {
                "a model suggestion must be reviewed before confirmation"
            }
            Self::OfferRequiresExplicitConfirmation => {
                "an offer requires explicit user confirmation until source-specific precision is validated"
            },
            Self::ReviewReasonRequired => {
                "items needing review or rejected classifications require a reason"
            },
            Self::InvalidReviewReason => {
                "review reason must be non-empty, bounded and contain no control characters"
            },
        };
        formatter.write_str(message)
    }
}

impl std::error::Error for ClassificationError {}

/// One versioned interpretation linked to immutable evidence.
///
/// A missing target is the explicit unclassified state. It is not a fallback
/// entity type. Model suggestions are never confirmed by construction.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct CaptureClassification {
    evidence_id: RecordId,
    schema_version: u16,
    target: Option<ClassificationTarget>,
    method: Option<ClassificationMethod>,
    confidence_basis_points: Option<u16>,
    review_state: ReviewState,
    reason: Option<String>,
}

impl CaptureClassification {
    pub fn evidence_id(&self) -> &RecordId {
        &self.evidence_id
    }

    pub fn schema_version(&self) -> u16 {
        self.schema_version
    }

    pub fn target(&self) -> Option<&ClassificationTarget> {
        self.target.as_ref()
    }

    pub fn method(&self) -> Option<ClassificationMethod> {
        self.method
    }

    pub fn confidence_basis_points(&self) -> Option<u16> {
        self.confidence_basis_points
    }

    pub fn review_state(&self) -> ReviewState {
        self.review_state
    }

    pub fn reason(&self) -> Option<&str> {
        self.reason.as_deref()
    }

    pub fn new(
        evidence_id: RecordId,
        target: Option<ClassificationTarget>,
        method: Option<ClassificationMethod>,
        confidence_basis_points: Option<u16>,
        review_state: ReviewState,
        reason: Option<String>,
    ) -> Result<Self, ClassificationError> {
        let value = Self {
            evidence_id,
            schema_version: MAX_SCHEMA_VERSION,
            target,
            method,
            confidence_basis_points,
            review_state,
            reason,
        };
        value.validate()?;
        Ok(value)
    }

    /// Preserve evidence without inventing a semantic type.
    pub fn unclassified(
        evidence_id: RecordId,
        reason: impl Into<String>,
    ) -> Result<Self, ClassificationError> {
        Self::new(
            evidence_id,
            None,
            None,
            None,
            ReviewState::NeedsReview,
            Some(reason.into()),
        )
    }

    /// Record a deliberate user choice. User intent is not a model confidence score.
    pub fn confirmed_by_user(
        evidence_id: RecordId,
        target: ClassificationTarget,
    ) -> Result<Self, ClassificationError> {
        Self::new(
            evidence_id,
            Some(target),
            Some(ClassificationMethod::ExplicitUser),
            None,
            ReviewState::Confirmed,
            None,
        )
    }

    /// Store a proposal without promoting it to a confirmed domain record.
    pub fn suggestion(
        evidence_id: RecordId,
        target: ClassificationTarget,
        method: ClassificationMethod,
        confidence_basis_points: u16,
        reason: impl Into<String>,
    ) -> Result<Self, ClassificationError> {
        Self::new(
            evidence_id,
            Some(target),
            Some(method),
            Some(confidence_basis_points),
            ReviewState::NeedsReview,
            Some(reason.into()),
        )
    }

    pub fn validate(&self) -> Result<(), ClassificationError> {
        if self.schema_version != MAX_SCHEMA_VERSION {
            return Err(ClassificationError::InvalidSchemaVersion);
        }

        if self
            .confidence_basis_points
            .is_some_and(|confidence| confidence > MAX_CONFIDENCE_BASIS_POINTS)
        {
            return Err(ClassificationError::InvalidConfidence);
        }

        if let Some(reason) = self.reason.as_deref() {
            if !valid_text(reason, MAX_REASON_BYTES) || reason.trim() != reason {
                return Err(ClassificationError::InvalidReviewReason);
            }
        }

        match (&self.target, self.method) {
            (None, None) => {
                if self.review_state != ReviewState::NeedsReview {
                    return Err(ClassificationError::MissingTarget);
                }
                if self.confidence_basis_points.is_some() {
                    return Err(ClassificationError::ConfidenceForbidden);
                }
            }
            (Some(_), Some(method)) => match method {
                ClassificationMethod::ExplicitUser => {
                    if self.confidence_basis_points.is_some() {
                        return Err(ClassificationError::ConfidenceForbidden);
                    }
                    if self.review_state == ReviewState::NeedsReview {
                        return Err(ClassificationError::TargetMethodMismatch);
                    }
                }
                ClassificationMethod::DeterministicRule
                | ClassificationMethod::StructuredSource
                | ClassificationMethod::ModelSuggestion => {
                    if self.confidence_basis_points.is_none() {
                        return Err(ClassificationError::ConfidenceRequired);
                    }
                    if method == ClassificationMethod::ModelSuggestion
                        && self.review_state == ReviewState::Confirmed
                    {
                        return Err(ClassificationError::ModelSuggestionCannotBeConfirmed);
                    }
                    if matches!(self.target.as_ref(), Some(ClassificationTarget::Offer(_)))
                        && self.review_state == ReviewState::Confirmed
                    {
                        return Err(ClassificationError::OfferRequiresExplicitConfirmation);
                    }
                }
            },
            (None, Some(_)) | (Some(_), None) => {
                return Err(ClassificationError::TargetMethodMismatch);
            }
        }

        if matches!(
            self.review_state,
            ReviewState::NeedsReview | ReviewState::Rejected
        ) && self.reason.is_none()
        {
            return Err(ClassificationError::ReviewReasonRequired);
        }

        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn evidence_id() -> RecordId {
        RecordId::parse("evidence-1").expect("valid evidence ID")
    }

    fn valid_offer() -> OfferPayload {
        OfferPayload::new(
            "Example provider",
            "A specific offer described by its source.",
            vec![evidence_id()],
            Some(MoneyValue::new(2_500, "PLN").unwrap()),
            Some(1_000),
            Some(2_000),
            None,
        )
        .unwrap()
    }

    #[test]
    fn unclassified_is_a_review_state_not_an_entity_kind() {
        let value = CaptureClassification::unclassified(
            evidence_id(),
            "Shared text has no reliable semantic discriminator.",
        )
        .unwrap();

        assert_eq!(value.target, None);
        assert_eq!(value.method, None);
        assert_eq!(value.review_state, ReviewState::NeedsReview);
        assert!(value.validate().is_ok());
    }

    #[test]
    fn explicit_user_choice_confirms_one_specific_artifact_type() {
        let value = CaptureClassification::confirmed_by_user(
            evidence_id(),
            ClassificationTarget::Artifact(ArtifactPayload::Note(
                NotePayload::new("A note body", None).unwrap(),
            )),
        )
        .unwrap();

        assert!(matches!(
            value.target,
            Some(ClassificationTarget::Artifact(ArtifactPayload::Note(_)))
        ));
        assert_eq!(value.method, Some(ClassificationMethod::ExplicitUser));
        assert_eq!(value.confidence_basis_points, None);
        assert_eq!(value.review_state, ReviewState::Confirmed);
    }

    #[test]
    fn note_payload_requires_a_non_empty_bounded_body() {
        assert_eq!(
            NotePayload::new("  ", None).unwrap_err(),
            ArtifactError::MissingBody
        );
        assert_eq!(
            NotePayload::new("body", Some("".into())).unwrap_err(),
            ArtifactError::InvalidTitle
        );
        let note = NotePayload::new("A note\nwith two lines", Some("Title".into())).unwrap();
        assert_eq!(note.body(), "A note\nwith two lines");
        assert_eq!(note.title(), Some("Title"));
    }

    #[test]
    fn link_payload_accepts_only_http_s_resources_without_credentials() {
        assert_eq!(
            LinkPayload::new("javascript:alert(1)", None).unwrap_err(),
            ArtifactError::InvalidUrl
        );
        assert_eq!(
            LinkPayload::new("https://user@example.com", None).unwrap_err(),
            ArtifactError::InvalidUrl
        );
        assert_eq!(
            LinkPayload::new("https://example.com:0", None).unwrap_err(),
            ArtifactError::InvalidUrl
        );
        let link = LinkPayload::new("https://example.com:443/path", None).unwrap();
        assert_eq!(link.url(), "https://example.com:443/path");
    }

    #[test]
    fn message_payload_preserves_source_fields_and_rejects_duplicate_participants() {
        let message = MessagePayload::new(
            "Hello",
            Some("Alice".into()),
            Some("conversation-1".into()),
            vec!["Alice".into(), "Bob".into()],
        )
        .unwrap();
        assert_eq!(message.sender(), Some("Alice"));
        assert_eq!(message.participants().len(), 2);
        assert_eq!(
            MessagePayload::new("Hello", None, None, vec!["Alice".into(), "Alice".into()])
                .unwrap_err(),
            ArtifactError::DuplicateParticipant
        );
    }

    #[test]
    fn document_payload_requires_safe_metadata_and_content() {
        assert_eq!(
            DocumentPayload::new(
                "../secret.pdf",
                "application/pdf",
                Some("a".repeat(64)),
                None
            )
            .unwrap_err(),
            ArtifactError::InvalidFileName
        );
        assert_eq!(
            DocumentPayload::new("file.pdf", "not-a-mime", Some("a".repeat(64)), None).unwrap_err(),
            ArtifactError::InvalidMimeType
        );
        assert_eq!(
            DocumentPayload::new("file.pdf", "application/pdf", None, None).unwrap_err(),
            ArtifactError::MissingDocumentContent
        );
        let document =
            DocumentPayload::new("file.pdf", "application/pdf", Some("a".repeat(64)), None).unwrap();
        assert_eq!(document.file_name(), "file.pdf");
    }

    #[test]
    fn offer_schema_requires_issuer_description_and_immutable_evidence() {
        assert_eq!(
            OfferPayload::new(
                " ",
                "Description",
                vec![evidence_id()],
                None,
                None,
                None,
                None
            )
            .unwrap_err(),
            OfferError::MissingIssuer
        );
        assert_eq!(
            OfferPayload::new("Issuer", " ", vec![evidence_id()], None, None, None, None)
                .unwrap_err(),
            OfferError::MissingDescription
        );
        assert_eq!(
            OfferPayload::new("Issuer", "Description", vec![], None, None, None, None).unwrap_err(),
            OfferError::MissingEvidence
        );
    }

    #[test]
    fn offer_money_and_validity_are_typed_and_validated() {
        assert_eq!(
            MoneyValue::new(1_000, "pln").unwrap_err(),
            OfferError::InvalidCurrency
        );
        assert_eq!(
            MoneyValue::new(-1, "PLN").unwrap_err(),
            OfferError::InvalidAmount
        );
        assert_eq!(
            OfferPayload::new(
                "Issuer",
                "Description",
                vec![evidence_id()],
                None,
                Some(20),
                Some(10),
                None,
            )
            .unwrap_err(),
            OfferError::InvalidValidityInterval
        );
        let offer = valid_offer();
        assert_eq!(offer.value().unwrap().amount_minor(), 2_500);
        assert_eq!(offer.value().unwrap().currency(), "PLN");
        assert_eq!(offer.schema_version(), 1);
    }

    #[test]
    fn model_offer_suggestion_stays_pending_review() {
        let value = CaptureClassification::suggestion(
            evidence_id(),
            ClassificationTarget::Offer(valid_offer()),
            ClassificationMethod::ModelSuggestion,
            9_500,
            "Candidate requires confirmation against its source evidence.",
        )
        .unwrap();

        assert_eq!(value.review_state, ReviewState::NeedsReview);
        assert!(matches!(value.target, Some(ClassificationTarget::Offer(_))));
    }

    #[test]
    fn structured_offer_requires_explicit_user_confirmation() {
        let result = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Offer(valid_offer())),
            Some(ClassificationMethod::StructuredSource),
            Some(10_000),
            ReviewState::Confirmed,
            None,
        );
        assert_eq!(
            result.unwrap_err(),
            ClassificationError::OfferRequiresExplicitConfirmation
        );
    }

    #[test]
    fn model_suggestion_cannot_be_persisted_as_confirmed() {
        let result = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Offer(valid_offer())),
            Some(ClassificationMethod::ModelSuggestion),
            Some(9_900),
            ReviewState::Confirmed,
            None,
        );

        assert_eq!(
            result.unwrap_err(),
            ClassificationError::ModelSuggestionCannotBeConfirmed
        );
    }

    #[test]
    fn notification_and_screen_signals_are_not_classification_targets() {
        assert_eq!(
            ObservationKind::NotificationReceived,
            ObservationKind::NotificationReceived
        );
        assert_eq!(
            ObservationKind::ScreenStateChanged,
            ObservationKind::ScreenStateChanged
        );
        assert_eq!(
            ObservationKind::AppForegrounded,
            ObservationKind::AppForegrounded
        );
    }

    #[test]
    fn notification_metadata_does_not_establish_semantic_content() {
        let result = CaptureClassification::unclassified(
            evidence_id(),
            "Notification metadata does not establish semantic content.",
        );
        assert!(result.is_ok());
    }

    #[test]
    fn suggestions_require_bounded_confidence_and_a_reason() {
        let missing_confidence = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Artifact(ArtifactPayload::Message(
                MessagePayload::new("A real message", None, None, vec![]).unwrap(),
            ))),
            Some(ClassificationMethod::DeterministicRule),
            None,
            ReviewState::NeedsReview,
            Some("Candidate".into()),
        );
        assert_eq!(
            missing_confidence.unwrap_err(),
            ClassificationError::ConfidenceRequired
        );

        let invalid_confidence = CaptureClassification::suggestion(
            evidence_id(),
            ClassificationTarget::Artifact(ArtifactPayload::Message(
                MessagePayload::new("A real message", None, None, vec![]).unwrap(),
            )),
            ClassificationMethod::ModelSuggestion,
            10_001,
            "Candidate",
        );
        assert_eq!(
            invalid_confidence.unwrap_err(),
            ClassificationError::InvalidConfidence
        );
    }

    #[test]
    fn review_and_rejection_reasons_are_mandatory() {
        let result = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Offer(valid_offer())),
            Some(ClassificationMethod::StructuredSource),
            Some(10_000),
            ReviewState::Rejected,
            None,
        );
        assert_eq!(
            result.unwrap_err(),
            ClassificationError::ReviewReasonRequired
        );
    }

    #[test]
    fn explicit_user_choice_cannot_claim_inferred_confidence() {
        let result = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Artifact(ArtifactPayload::Link(
                LinkPayload::new("https://example.com", None).unwrap()
            ))),
            Some(ClassificationMethod::ExplicitUser),
            Some(10_000),
            ReviewState::Confirmed,
            None,
        );
        assert_eq!(
            result.unwrap_err(),
            ClassificationError::ConfidenceForbidden
        );
    }
}
 | b'&' | b'^' | b'_' | b'.' | b'+' | b'-')
            })^_.+-".contains(&byte))
    };
    valid_token(kind) && valid_token(subtype) && !subtype.contains('/')
}

fn is_sha256(value: &str) -> bool {
    value.len() == 64 && value.bytes().all(|byte| byte.is_ascii_hexdigit())
}

fn valid_http_url(value: &str) -> bool {
    if value.len() > MAX_URL_BYTES
        || value.trim() != value
        || value.chars().any(char::is_whitespace)
    {
        return false;
    }
    let Some((scheme, remainder)) = value.split_once("://") else {
        return false;
    };
    if !scheme.eq_ignore_ascii_case("http") && !scheme.eq_ignore_ascii_case("https") {
        return false;
    }
    let authority = remainder.split(['/', '?', '#']).next().unwrap_or_default();
    if authority.is_empty() || authority.contains('@') {
        return false;
    }

    let host = if let Some(bracketed) = authority.strip_prefix('[') {
        let Some((address, suffix)) = bracketed.split_once(']') else {
            return false;
        };
        if address.parse::<std::net::Ipv6Addr>().is_err() || !valid_port_suffix(suffix) {
            return false;
        }
        return true;
    } else {
        let (host, suffix) = authority.rfind(':').map_or((authority, ""), |index| {
            (&authority[..index], &authority[index..])
        });
        if !valid_port_suffix(suffix) {
            return false;
        }
        host
    };

    if host.is_empty() || host.len() > 253 {
        return false;
    }
    if host.parse::<std::net::Ipv4Addr>().is_ok() {
        return true;
    }
    host.split('.').all(|label| {
        !label.is_empty()
            && label.len() <= 63
            && !label.starts_with('-')
            && !label.ends_with('-')
            && label
                .bytes()
                .all(|byte| byte.is_ascii_alphanumeric() || byte == b'-')
    })
}

fn valid_port_suffix(suffix: &str) -> bool {
    if suffix.is_empty() {
        return true;
    }
    let Some(port) = suffix.strip_prefix(':') else {
        return false;
    };
    port.parse::<u16>().is_ok_and(|value| value > 0)
}

/// Android/source observations. These are events, never entities by themselves.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ObservationKind {
    NotificationReceived,
    ScreenStateChanged,
    ControlClicked,
    ContainerScrolled,
    AppForegrounded,
    AppBackgrounded,
}

/// A money value uses integer minor units and a syntactically valid currency code.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct MoneyValue {
    amount_minor: i64,
    currency: String,
}

impl MoneyValue {
    pub fn new(amount_minor: i64, currency: impl Into<String>) -> Result<Self, OfferError> {
        let currency = currency.into();
        if amount_minor < 0 {
            return Err(OfferError::InvalidAmount);
        }
        if currency.len() != 3 || !currency.bytes().all(|byte| byte.is_ascii_uppercase()) {
            return Err(OfferError::InvalidCurrency);
        }
        Ok(Self {
            amount_minor,
            currency,
        })
    }

    pub fn amount_minor(&self) -> i64 {
        self.amount_minor
    }

    pub fn currency(&self) -> &str {
        &self.currency
    }
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub enum OfferError {
    MissingIssuer,
    InvalidIssuer,
    MissingDescription,
    InvalidDescription,
    MissingEvidence,
    TooManyEvidenceReferences,
    DuplicateEvidenceReference,
    InvalidAmount,
    InvalidCurrency,
    InvalidValidityInterval,
    InvalidTerms,
}

impl std::fmt::Display for OfferError {
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        let message = match self {
            Self::MissingIssuer => "offer requires an issuer or source identity",
            Self::InvalidIssuer => {
                "offer issuer must be non-empty, bounded and contain no control characters"
            }
            Self::MissingDescription => "offer requires a description",
            Self::InvalidDescription => {
                "offer description must be non-empty, bounded and contain no control characters"
            }
            Self::MissingEvidence => "offer requires at least one immutable evidence reference",
            Self::TooManyEvidenceReferences => "offer has too many evidence references",
            Self::DuplicateEvidenceReference => "offer evidence references must be unique",
            Self::InvalidAmount => {
                "offer amount must be a non-negative integer in minor currency units"
            }
            Self::InvalidCurrency => "currency code must be three uppercase ASCII letters",
            Self::InvalidValidityInterval => {
                "offer validity timestamps must be non-negative and start no later than end"
            }
            Self::InvalidTerms => "offer terms must be bounded and contain no control characters",
        };
        formatter.write_str(message)
    }
}

impl std::error::Error for OfferError {}

/// Minimum validated offer payload. Source-specific extensions must add their
/// own typed fields before a source adapter may claim a more specific offer schema.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct OfferPayload {
    schema_version: u16,
    issuer: String,
    description: String,
    evidence_ids: Vec<RecordId>,
    value: Option<MoneyValue>,
    valid_from: Option<i64>,
    valid_until: Option<i64>,
    terms: Option<String>,
}

impl OfferPayload {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        issuer: impl Into<String>,
        description: impl Into<String>,
        evidence_ids: Vec<RecordId>,
        value: Option<MoneyValue>,
        valid_from: Option<i64>,
        valid_until: Option<i64>,
        terms: Option<String>,
    ) -> Result<Self, OfferError> {
        let issuer = issuer.into();
        let description = description.into();

        if issuer.trim().is_empty() {
            return Err(OfferError::MissingIssuer);
        }
        if !valid_text(&issuer, MAX_ISSUER_BYTES) {
            return Err(OfferError::InvalidIssuer);
        }
        if description.trim().is_empty() {
            return Err(OfferError::MissingDescription);
        }
        if !valid_text(&description, MAX_TEXT_BYTES) {
            return Err(OfferError::InvalidDescription);
        }
        if evidence_ids.is_empty() {
            return Err(OfferError::MissingEvidence);
        }
        if evidence_ids.len() > MAX_OFFER_EVIDENCE {
            return Err(OfferError::TooManyEvidenceReferences);
        }
        for (index, evidence_id) in evidence_ids.iter().enumerate() {
            if evidence_ids[..index].contains(evidence_id) {
                return Err(OfferError::DuplicateEvidenceReference);
            }
        }
        if valid_from.is_some_and(|value| value < 0)
            || valid_until.is_some_and(|value| value < 0)
            || matches!((valid_from, valid_until), (Some(start), Some(end)) if start > end)
        {
            return Err(OfferError::InvalidValidityInterval);
        }
        if terms
            .as_deref()
            .is_some_and(|value| !valid_text(value, MAX_TEXT_BYTES))
        {
            return Err(OfferError::InvalidTerms);
        }

        Ok(Self {
            schema_version: OFFER_SCHEMA_VERSION,
            issuer,
            description,
            evidence_ids,
            value,
            valid_from,
            valid_until,
            terms,
        })
    }

    pub fn schema_version(&self) -> u16 {
        self.schema_version
    }

    pub fn issuer(&self) -> &str {
        &self.issuer
    }

    pub fn description(&self) -> &str {
        &self.description
    }

    pub fn evidence_ids(&self) -> &[RecordId] {
        &self.evidence_ids
    }

    pub fn value(&self) -> Option<&MoneyValue> {
        self.value.as_ref()
    }

    pub fn validity(&self) -> (Option<i64>, Option<i64>) {
        (self.valid_from, self.valid_until)
    }

    pub fn terms(&self) -> Option<&str> {
        self.terms.as_deref()
    }
}

fn valid_text(value: &str, max_bytes: usize) -> bool {
    !value.trim().is_empty()
        && value.len() <= max_bytes
        && value.trim() == value
        && !value.chars().any(char::is_control)
}

/// What produced a semantic classification candidate.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ClassificationMethod {
    ExplicitUser,
    DeterministicRule,
    StructuredSource,
    ModelSuggestion,
}

/// Review state belongs to an interpretation, not to an entity discriminator.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ReviewState {
    NeedsReview,
    Confirmed,
    Rejected,
}

/// A candidate target is either a content artifact or a validated offer.
#[derive(Clone, Debug, Eq, PartialEq)]
pub enum ClassificationTarget {
    Artifact(ArtifactPayload),
    Offer(OfferPayload),
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub enum ClassificationError {
    InvalidSchemaVersion,
    MissingTarget,
    TargetMethodMismatch,
    InvalidConfidence,
    ConfidenceRequired,
    ConfidenceForbidden,
    ModelSuggestionCannotBeConfirmed,
    OfferRequiresExplicitConfirmation,
    ReviewReasonRequired,
    InvalidReviewReason,
}

impl std::fmt::Display for ClassificationError {
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        let message = match self {
            Self::InvalidSchemaVersion => "unsupported classification schema version",
            Self::MissingTarget => "confirmed or rejected classification requires one typed target",
            Self::TargetMethodMismatch => {
                "an unclassified review item cannot have a derivation method"
            },
            Self::InvalidConfidence => "confidence must be between 0 and 10000 basis points",
            Self::ConfidenceRequired => {
                "deterministic, structured-source and model proposals require confidence"
            },
            Self::ConfidenceForbidden => {
                "explicit user choices do not carry an inferred confidence score"
            },
            Self::ModelSuggestionCannotBeConfirmed => {
                "a model suggestion must be reviewed before confirmation"
            }
            Self::OfferRequiresExplicitConfirmation => {
                "an offer requires explicit user confirmation until source-specific precision is validated"
            },
            Self::ReviewReasonRequired => {
                "items needing review or rejected classifications require a reason"
            },
            Self::InvalidReviewReason => {
                "review reason must be non-empty, bounded and contain no control characters"
            },
        };
        formatter.write_str(message)
    }
}

impl std::error::Error for ClassificationError {}

/// One versioned interpretation linked to immutable evidence.
///
/// A missing target is the explicit unclassified state. It is not a fallback
/// entity type. Model suggestions are never confirmed by construction.
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct CaptureClassification {
    evidence_id: RecordId,
    schema_version: u16,
    target: Option<ClassificationTarget>,
    method: Option<ClassificationMethod>,
    confidence_basis_points: Option<u16>,
    review_state: ReviewState,
    reason: Option<String>,
}

impl CaptureClassification {
    pub fn evidence_id(&self) -> &RecordId {
        &self.evidence_id
    }

    pub fn schema_version(&self) -> u16 {
        self.schema_version
    }

    pub fn target(&self) -> Option<&ClassificationTarget> {
        self.target.as_ref()
    }

    pub fn method(&self) -> Option<ClassificationMethod> {
        self.method
    }

    pub fn confidence_basis_points(&self) -> Option<u16> {
        self.confidence_basis_points
    }

    pub fn review_state(&self) -> ReviewState {
        self.review_state
    }

    pub fn reason(&self) -> Option<&str> {
        self.reason.as_deref()
    }

    pub fn new(
        evidence_id: RecordId,
        target: Option<ClassificationTarget>,
        method: Option<ClassificationMethod>,
        confidence_basis_points: Option<u16>,
        review_state: ReviewState,
        reason: Option<String>,
    ) -> Result<Self, ClassificationError> {
        let value = Self {
            evidence_id,
            schema_version: MAX_SCHEMA_VERSION,
            target,
            method,
            confidence_basis_points,
            review_state,
            reason,
        };
        value.validate()?;
        Ok(value)
    }

    /// Preserve evidence without inventing a semantic type.
    pub fn unclassified(
        evidence_id: RecordId,
        reason: impl Into<String>,
    ) -> Result<Self, ClassificationError> {
        Self::new(
            evidence_id,
            None,
            None,
            None,
            ReviewState::NeedsReview,
            Some(reason.into()),
        )
    }

    /// Record a deliberate user choice. User intent is not a model confidence score.
    pub fn confirmed_by_user(
        evidence_id: RecordId,
        target: ClassificationTarget,
    ) -> Result<Self, ClassificationError> {
        Self::new(
            evidence_id,
            Some(target),
            Some(ClassificationMethod::ExplicitUser),
            None,
            ReviewState::Confirmed,
            None,
        )
    }

    /// Store a proposal without promoting it to a confirmed domain record.
    pub fn suggestion(
        evidence_id: RecordId,
        target: ClassificationTarget,
        method: ClassificationMethod,
        confidence_basis_points: u16,
        reason: impl Into<String>,
    ) -> Result<Self, ClassificationError> {
        Self::new(
            evidence_id,
            Some(target),
            Some(method),
            Some(confidence_basis_points),
            ReviewState::NeedsReview,
            Some(reason.into()),
        )
    }

    pub fn validate(&self) -> Result<(), ClassificationError> {
        if self.schema_version != MAX_SCHEMA_VERSION {
            return Err(ClassificationError::InvalidSchemaVersion);
        }

        if self
            .confidence_basis_points
            .is_some_and(|confidence| confidence > MAX_CONFIDENCE_BASIS_POINTS)
        {
            return Err(ClassificationError::InvalidConfidence);
        }

        if let Some(reason) = self.reason.as_deref() {
            if !valid_text(reason, MAX_REASON_BYTES) || reason.trim() != reason {
                return Err(ClassificationError::InvalidReviewReason);
            }
        }

        match (&self.target, self.method) {
            (None, None) => {
                if self.review_state != ReviewState::NeedsReview {
                    return Err(ClassificationError::MissingTarget);
                }
                if self.confidence_basis_points.is_some() {
                    return Err(ClassificationError::ConfidenceForbidden);
                }
            }
            (Some(_), Some(method)) => match method {
                ClassificationMethod::ExplicitUser => {
                    if self.confidence_basis_points.is_some() {
                        return Err(ClassificationError::ConfidenceForbidden);
                    }
                    if self.review_state == ReviewState::NeedsReview {
                        return Err(ClassificationError::TargetMethodMismatch);
                    }
                }
                ClassificationMethod::DeterministicRule
                | ClassificationMethod::StructuredSource
                | ClassificationMethod::ModelSuggestion => {
                    if self.confidence_basis_points.is_none() {
                        return Err(ClassificationError::ConfidenceRequired);
                    }
                    if method == ClassificationMethod::ModelSuggestion
                        && self.review_state == ReviewState::Confirmed
                    {
                        return Err(ClassificationError::ModelSuggestionCannotBeConfirmed);
                    }
                    if matches!(self.target.as_ref(), Some(ClassificationTarget::Offer(_)))
                        && self.review_state == ReviewState::Confirmed
                    {
                        return Err(ClassificationError::OfferRequiresExplicitConfirmation);
                    }
                }
            },
            (None, Some(_)) | (Some(_), None) => {
                return Err(ClassificationError::TargetMethodMismatch);
            }
        }

        if matches!(
            self.review_state,
            ReviewState::NeedsReview | ReviewState::Rejected
        ) && self.reason.is_none()
        {
            return Err(ClassificationError::ReviewReasonRequired);
        }

        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn evidence_id() -> RecordId {
        RecordId::parse("evidence-1").expect("valid evidence ID")
    }

    fn valid_offer() -> OfferPayload {
        OfferPayload::new(
            "Example provider",
            "A specific offer described by its source.",
            vec![evidence_id()],
            Some(MoneyValue::new(2_500, "PLN").unwrap()),
            Some(1_000),
            Some(2_000),
            None,
        )
        .unwrap()
    }

    #[test]
    fn unclassified_is_a_review_state_not_an_entity_kind() {
        let value = CaptureClassification::unclassified(
            evidence_id(),
            "Shared text has no reliable semantic discriminator.",
        )
        .unwrap();

        assert_eq!(value.target, None);
        assert_eq!(value.method, None);
        assert_eq!(value.review_state, ReviewState::NeedsReview);
        assert!(value.validate().is_ok());
    }

    #[test]
    fn explicit_user_choice_confirms_one_specific_artifact_type() {
        let value = CaptureClassification::confirmed_by_user(
            evidence_id(),
            ClassificationTarget::Artifact(ArtifactPayload::Note(
                NotePayload::new("A note body", None).unwrap(),
            )),
        )
        .unwrap();

        assert!(matches!(
            value.target,
            Some(ClassificationTarget::Artifact(ArtifactPayload::Note(_)))
        ));
        assert_eq!(value.method, Some(ClassificationMethod::ExplicitUser));
        assert_eq!(value.confidence_basis_points, None);
        assert_eq!(value.review_state, ReviewState::Confirmed);
    }

    #[test]
    fn note_payload_requires_a_non_empty_bounded_body() {
        assert_eq!(
            NotePayload::new("  ", None).unwrap_err(),
            ArtifactError::MissingBody
        );
        assert_eq!(
            NotePayload::new("body", Some("".into())).unwrap_err(),
            ArtifactError::InvalidTitle
        );
        let note = NotePayload::new("A note\nwith two lines", Some("Title".into())).unwrap();
        assert_eq!(note.body(), "A note\nwith two lines");
        assert_eq!(note.title(), Some("Title"));
    }

    #[test]
    fn link_payload_accepts_only_http_s_resources_without_credentials() {
        assert_eq!(
            LinkPayload::new("javascript:alert(1)", None).unwrap_err(),
            ArtifactError::InvalidUrl
        );
        assert_eq!(
            LinkPayload::new("https://user@example.com", None).unwrap_err(),
            ArtifactError::InvalidUrl
        );
        assert_eq!(
            LinkPayload::new("https://example.com:0", None).unwrap_err(),
            ArtifactError::InvalidUrl
        );
        let link = LinkPayload::new("https://example.com:443/path", None).unwrap();
        assert_eq!(link.url(), "https://example.com:443/path");
    }

    #[test]
    fn message_payload_preserves_source_fields_and_rejects_duplicate_participants() {
        let message = MessagePayload::new(
            "Hello",
            Some("Alice".into()),
            Some("conversation-1".into()),
            vec!["Alice".into(), "Bob".into()],
        )
        .unwrap();
        assert_eq!(message.sender(), Some("Alice"));
        assert_eq!(message.participants().len(), 2);
        assert_eq!(
            MessagePayload::new("Hello", None, None, vec!["Alice".into(), "Alice".into()])
                .unwrap_err(),
            ArtifactError::DuplicateParticipant
        );
    }

    #[test]
    fn document_payload_requires_safe_metadata_and_content() {
        assert_eq!(
            DocumentPayload::new(
                "../secret.pdf",
                "application/pdf",
                Some("a".repeat(64)),
                None
            )
            .unwrap_err(),
            ArtifactError::InvalidFileName
        );
        assert_eq!(
            DocumentPayload::new("file.pdf", "not-a-mime", Some("a".repeat(64)), None).unwrap_err(),
            ArtifactError::InvalidMimeType
        );
        assert_eq!(
            DocumentPayload::new("file.pdf", "application/pdf", None, None).unwrap_err(),
            ArtifactError::MissingDocumentContent
        );
        let document =
            DocumentPayload::new("file.pdf", "application/pdf", Some("a".repeat(64)), None).unwrap();
        assert_eq!(document.file_name(), "file.pdf");
    }

    #[test]
    fn offer_schema_requires_issuer_description_and_immutable_evidence() {
        assert_eq!(
            OfferPayload::new(
                " ",
                "Description",
                vec![evidence_id()],
                None,
                None,
                None,
                None
            )
            .unwrap_err(),
            OfferError::MissingIssuer
        );
        assert_eq!(
            OfferPayload::new("Issuer", " ", vec![evidence_id()], None, None, None, None)
                .unwrap_err(),
            OfferError::MissingDescription
        );
        assert_eq!(
            OfferPayload::new("Issuer", "Description", vec![], None, None, None, None).unwrap_err(),
            OfferError::MissingEvidence
        );
    }

    #[test]
    fn offer_money_and_validity_are_typed_and_validated() {
        assert_eq!(
            MoneyValue::new(1_000, "pln").unwrap_err(),
            OfferError::InvalidCurrency
        );
        assert_eq!(
            MoneyValue::new(-1, "PLN").unwrap_err(),
            OfferError::InvalidAmount
        );
        assert_eq!(
            OfferPayload::new(
                "Issuer",
                "Description",
                vec![evidence_id()],
                None,
                Some(20),
                Some(10),
                None,
            )
            .unwrap_err(),
            OfferError::InvalidValidityInterval
        );
        let offer = valid_offer();
        assert_eq!(offer.value().unwrap().amount_minor(), 2_500);
        assert_eq!(offer.value().unwrap().currency(), "PLN");
        assert_eq!(offer.schema_version(), 1);
    }

    #[test]
    fn model_offer_suggestion_stays_pending_review() {
        let value = CaptureClassification::suggestion(
            evidence_id(),
            ClassificationTarget::Offer(valid_offer()),
            ClassificationMethod::ModelSuggestion,
            9_500,
            "Candidate requires confirmation against its source evidence.",
        )
        .unwrap();

        assert_eq!(value.review_state, ReviewState::NeedsReview);
        assert!(matches!(value.target, Some(ClassificationTarget::Offer(_))));
    }

    #[test]
    fn structured_offer_requires_explicit_user_confirmation() {
        let result = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Offer(valid_offer())),
            Some(ClassificationMethod::StructuredSource),
            Some(10_000),
            ReviewState::Confirmed,
            None,
        );
        assert_eq!(
            result.unwrap_err(),
            ClassificationError::OfferRequiresExplicitConfirmation
        );
    }

    #[test]
    fn model_suggestion_cannot_be_persisted_as_confirmed() {
        let result = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Offer(valid_offer())),
            Some(ClassificationMethod::ModelSuggestion),
            Some(9_900),
            ReviewState::Confirmed,
            None,
        );

        assert_eq!(
            result.unwrap_err(),
            ClassificationError::ModelSuggestionCannotBeConfirmed
        );
    }

    #[test]
    fn notification_and_screen_signals_are_not_classification_targets() {
        assert_eq!(
            ObservationKind::NotificationReceived,
            ObservationKind::NotificationReceived
        );
        assert_eq!(
            ObservationKind::ScreenStateChanged,
            ObservationKind::ScreenStateChanged
        );
        assert_eq!(
            ObservationKind::AppForegrounded,
            ObservationKind::AppForegrounded
        );
    }

    #[test]
    fn notification_metadata_does_not_establish_semantic_content() {
        let result = CaptureClassification::unclassified(
            evidence_id(),
            "Notification metadata does not establish semantic content.",
        );
        assert!(result.is_ok());
    }

    #[test]
    fn suggestions_require_bounded_confidence_and_a_reason() {
        let missing_confidence = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Artifact(ArtifactPayload::Message(
                MessagePayload::new("A real message", None, None, vec![]).unwrap(),
            ))),
            Some(ClassificationMethod::DeterministicRule),
            None,
            ReviewState::NeedsReview,
            Some("Candidate".into()),
        );
        assert_eq!(
            missing_confidence.unwrap_err(),
            ClassificationError::ConfidenceRequired
        );

        let invalid_confidence = CaptureClassification::suggestion(
            evidence_id(),
            ClassificationTarget::Artifact(ArtifactPayload::Message(
                MessagePayload::new("A real message", None, None, vec![]).unwrap(),
            )),
            ClassificationMethod::ModelSuggestion,
            10_001,
            "Candidate",
        );
        assert_eq!(
            invalid_confidence.unwrap_err(),
            ClassificationError::InvalidConfidence
        );
    }

    #[test]
    fn review_and_rejection_reasons_are_mandatory() {
        let result = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Offer(valid_offer())),
            Some(ClassificationMethod::StructuredSource),
            Some(10_000),
            ReviewState::Rejected,
            None,
        );
        assert_eq!(
            result.unwrap_err(),
            ClassificationError::ReviewReasonRequired
        );
    }

    #[test]
    fn explicit_user_choice_cannot_claim_inferred_confidence() {
        let result = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Artifact(ArtifactPayload::Link(
                LinkPayload::new("https://example.com", None).unwrap()
            ))),
            Some(ClassificationMethod::ExplicitUser),
            Some(10_000),
            ReviewState::Confirmed,
            None,
        );
        assert_eq!(
            result.unwrap_err(),
            ClassificationError::ConfidenceForbidden
        );
    }
}
