package com.kbi.onboarding.application.model;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** An application that waits for an operator: no data about the customer (PRD-004 FR-018). */
public record RecoveryEntry(UUID applicationId, Instant since, @Nullable String reasonCode) {}
