package com.kbi.review.application.model;

import java.util.UUID;

/** A recovery whose records are due for erasure. */
public record DueRecovery(UUID recoveryId, UUID applicationId) {}
