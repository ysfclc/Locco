//! Typed capture interpretation, deliberately separate from acquisition and observation.
//!
//! A source says where material came from. Evidence preserves what was acquired.
//! An observation says what an adapter saw happen. A classification proposes or
//! confirms what the evidence means. These are separate namespaces: notification
//! categories and UI event names are never domain entity kinds.

use crate::records::RecordId;

const MAX_REASON_BYTES: usize = 1_024;
const SCHEMA_VERSION: u16 = 1;
const MAX_CONFIDENCE_BASIS_POINTS: u16 = 10_000;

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

/// Stable domain objects that may be connected across sources.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum EntityKind {
    Person,
    Organization,
    Place,
    Object,
    Product,
    Offer,
    Task,
    Transaction,
    Event,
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

/// A candidate target is either a content artifact or a domain entity.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ClassificationTarget {
    Artifact(ArtifactKind),
    Entity(EntityKind),
}

#[derive(Clone, Debug, Eq, PartialEq)]
pub enum ClassificationError {
    InvalidSchemaVersion,
    MissingTarget,
    MissingMethod,
    TargetMethodMismatch,
    InvalidConfidence,
    ConfidenceRequired,
    ConfidenceForbidden,
    ModelSuggestionCannotBeConfirmed,
    ReviewReasonRequired,
    InvalidReviewReason,
}

impl std::fmt::Display for ClassificationError {
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        let message = match self {
            Self::InvalidSchemaVersion => "unsupported classification schema version",
            Self::MissingTarget => "confirmed or rejected classification requires one typed target",
            Self::MissingMethod => "a typed classification requires its derivation method",
            Self::TargetMethodMismatch => "an unclassified review item cannot have a derivation method",
            Self::InvalidConfidence => "confidence must be between 0 and 10000 basis points",
            Self::ConfidenceRequired => "deterministic, structured-source and model proposals require confidence",
            Self::ConfidenceForbidden => "explicit user choices do not carry an inferred confidence score",
            Self::ModelSuggestionCannotBeConfirmed => "a model suggestion must be reviewed before confirmation",
            Self::ReviewReasonRequired => "items needing review or rejected classifications require a reason",
            Self::InvalidReviewReason => "review reason must be non-empty, bounded and contain no control characters",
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
            schema_version: SCHEMA_VERSION,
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
        if self.schema_version != SCHEMA_VERSION {
            return Err(ClassificationError::InvalidSchemaVersion);
        }

        if let Some(confidence) = self.confidence_basis_points {
            if confidence > MAX_CONFIDENCE_BASIS_POINTS {
                return Err(ClassificationError::InvalidConfidence);
            }
        }

        if let Some(reason) = self.reason.as_deref() {
            if reason.trim().is_empty()
                || reason.len() > MAX_REASON_BYTES
                || reason.trim() != reason
                || reason.chars().any(char::is_control)
            {
                return Err(ClassificationError::InvalidReviewReason);
            }
        }

        match (self.target, self.method) {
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
                }
            },
            (None, Some(_)) | (Some(_), None) => {
                return Err(ClassificationError::TargetMethodMismatch);
            }
        }

        if matches!(self.review_state, ReviewState::NeedsReview | ReviewState::Rejected)
            && self.reason.is_none()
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
    fn explicit_user_choice_confirms_one_specific_type() {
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
    fn model_offer_suggestion_stays_pending_review() {
        let value = CaptureClassification::suggestion(
            evidence_id(),
            ClassificationTarget::Entity(EntityKind::Offer),
            ClassificationMethod::ModelSuggestion,
            9_500,
            "Candidate requires confirmation against its source evidence.",
        )
        .unwrap();

        assert_eq!(value.review_state, ReviewState::NeedsReview);
        assert_eq!(
            value.target,
            Some(ClassificationTarget::Entity(EntityKind::Offer))
        );
    }

    #[test]
    fn model_suggestion_cannot_be_persisted_as_confirmed() {
        let result = CaptureClassification::new(
            evidence_id(),
            Some(ClassificationTarget::Entity(EntityKind::Offer)),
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
    fn notification_and_screen_signals_are_not_domain_entity_kinds() {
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
            Some(ClassificationTarget::Entity(EntityKind::Offer)),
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
