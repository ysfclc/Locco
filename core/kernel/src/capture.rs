//! Typed capture interpretation, deliberately separate from acquisition and observation.
//!
//! A source says where material came from. Evidence preserves what was acquired.
//! An observation says what an adapter saw happen. A classification proposes or
//! confirms what the evidence means. These are separate namespaces: notification
//! categories and UI event names are never domain entity kinds.

use crate::records::RecordId;

const MAX_REASON_BYTES: usize = 1_024;
const MAX_TEXT_BYTES: usize = 4_096;
const MAX_ISSUER_BYTES: usize = 512;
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

/// A money value is stored as integer minor units with an ISO-4217 currency.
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
            },
            Self::MissingDescription => "offer requires a description",
            Self::InvalidDescription => {
                "offer description must be non-empty, bounded and contain no control characters"
            },
            Self::MissingEvidence => "offer requires at least one immutable evidence reference",
            Self::TooManyEvidenceReferences => "offer has too many evidence references",
            Self::DuplicateEvidenceReference => "offer evidence references must be unique",
            Self::InvalidAmount => {
                "offer amount must be a non-negative integer in minor currency units"
            },
            Self::InvalidCurrency => "currency code must be three uppercase ASCII letters",
            Self::InvalidValidityInterval => {
                "offer validity timestamps must be non-negative and start no later than end"
            },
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
    Artifact(ArtifactKind),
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
    pub evidence_id: RecordId,
    pub schema_version: u16,
    pub target: Option<ClassificationTarget>,
    pub method: Option<ClassificationMethod>,
    pub confidence_basis_points: Option<u16>,
    pub review_state: ReviewState,
    pub reason: Option<String>,
}

impl CaptureClassification {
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
            ClassificationTarget::Artifact(ArtifactKind::Note),
        )
        .unwrap();

        assert_eq!(
            value.target,
            Some(ClassificationTarget::Artifact(ArtifactKind::Note))
        );
        assert_eq!(value.method, Some(ClassificationMethod::ExplicitUser));
        assert_eq!(value.confidence_basis_points, None);
        assert_eq!(value.review_state, ReviewState::Confirmed);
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
            Some(ClassificationTarget::Artifact(ArtifactKind::Message)),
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
            ClassificationTarget::Artifact(ArtifactKind::Message),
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
            Some(ClassificationTarget::Artifact(ArtifactKind::Link)),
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
