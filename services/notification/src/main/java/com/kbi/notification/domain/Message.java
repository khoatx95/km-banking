package com.kbi.notification.domain;

import java.time.Instant;
import java.util.UUID;

/** One message about one change of an application. */
public record Message(UUID id, UUID applicationId, MessageKind kind, Instant createdAt) {}
