package com.kbi.identity.application.model;

import com.kbi.identity.domain.NextAction;
import com.kbi.identity.domain.RecoveryStatus;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * All that the new device is told (PRD-005 FR-006): no name, no number and nothing about the
 * earlier credentials. The application is named only once the recovery is completed.
 */
public record RecoveryView(
    UUID recoveryId,
    RecoveryStatus status,
    NextAction nextAction,
    @Nullable String reason,
    @Nullable UUID applicationId) {}
