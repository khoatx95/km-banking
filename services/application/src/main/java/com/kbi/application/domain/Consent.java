package com.kbi.application.domain;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A consent with its purpose, text version and time (PRD-001 FR-014). A consent to a recovery names
 * the recovery, and no other consent names one.
 */
public record Consent(
    UUID id,
    UUID applicationId,
    ConsentPurpose purpose,
    String textVersion,
    @Nullable UUID recoveryId,
    Instant recordedAt,
    String recordedBy) {}
