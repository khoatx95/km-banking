package com.kbi.audit.application.model;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** An auditor's search (FR-021); {@code before} is the cursor, the position to continue below. */
public record SearchCriteria(
    @Nullable UUID applicationId,
    @Nullable String actor,
    @Nullable String action,
    @Nullable Instant from,
    @Nullable Instant to,
    @Nullable Long before,
    int limit) {}
