package com.kbi.identity.domain;

import java.util.UUID;

/**
 * The credentials of one application stop working (PRD-005 FR-001 to FR-004). Only a completed
 * recovery ends it.
 *
 * @param applicationId the application
 * @param cause why
 * @param actor who asked for it: a code or the subject of a staff member
 * @param reasonCode the reason as a code
 */
public record Suspension(
    UUID applicationId, SuspensionCause cause, String actor, String reasonCode) {}
