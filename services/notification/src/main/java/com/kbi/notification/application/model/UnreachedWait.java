package com.kbi.notification.application.model;

import java.util.UUID;

/** A recovery that waits, which no channel has told the customer. */
public record UnreachedWait(UUID recoveryId, UUID applicationId) {}
