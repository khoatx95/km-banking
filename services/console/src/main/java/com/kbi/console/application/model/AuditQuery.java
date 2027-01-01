package com.kbi.console.application.model;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What an auditor searches for; an absent value does not restrict (PRD-004 FR-020).
 *
 * @param applicationId the application
 * @param actor who acted
 * @param action what was done
 * @param from the earliest time
 * @param to the time before which it happened
 */
public record AuditQuery(
    @Nullable UUID applicationId,
    @Nullable String actor,
    @Nullable String action,
    @Nullable Instant from,
    @Nullable Instant to) {}
