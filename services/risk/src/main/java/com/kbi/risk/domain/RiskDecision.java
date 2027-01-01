package com.kbi.risk.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One decision about an application (PRD-001 FR-029, FR-030).
 *
 * @param decisionId the decision
 * @param applicationId the application
 * @param commandId the command it answered
 * @param facts what it was decided from
 * @param verdict what the rules said
 * @param decidedAt when
 * @param policyVersion the approved rules that were applied
 */
public record RiskDecision(
    UUID decisionId,
    UUID applicationId,
    UUID commandId,
    Facts facts,
    Verdict verdict,
    Instant decidedAt,
    String policyVersion) {}
