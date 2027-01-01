package com.kbi.integration.domain;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An operation as the service remembers it: identifiers and outcome, never the data sent.
 *
 * @param outcome null while the operation runs
 */
public record StoredOperation(
    UUID id,
    UUID applicationId,
    Operation operation,
    String provider,
    String caller,
    String reference,
    @Nullable Outcome outcome,
    @Nullable String providerReference,
    int attempts,
    Instant startedAt) {}
