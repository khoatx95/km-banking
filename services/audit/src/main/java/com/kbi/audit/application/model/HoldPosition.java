package com.kbi.audit.application.model;

import java.time.Instant;
import java.util.UUID;

/** Where a page of requests ends: the next page starts after this one. */
public record HoldPosition(Instant requestedAt, UUID requestId) {}
