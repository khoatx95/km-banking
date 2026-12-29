package com.kbi.integration.application.model;

import com.kbi.integration.domain.Reply;
import java.time.Instant;
import java.util.UUID;

/** An operation with its identifier, the time and the reply. */
public record Performed<T>(UUID operationId, Instant at, Reply<T> reply) {}
