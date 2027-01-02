package com.kbi.notification.domain;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One message about one change of an application or of a recovery of its credentials. */
public record Message(
    UUID id, UUID applicationId, MessageKind kind, Instant createdAt, @Nullable UUID recoveryId) {}
