package com.kbi.application.domain;

import java.time.Instant;
import java.util.UUID;

/** A consent with its purpose, text version and time (PRD-001 FR-014). */
public record Consent(
    UUID id,
    UUID applicationId,
    ConsentPurpose purpose,
    String textVersion,
    Instant recordedAt,
    String recordedBy) {}
