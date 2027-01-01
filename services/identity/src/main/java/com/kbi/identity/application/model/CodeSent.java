package com.kbi.identity.application.model;

import java.time.Instant;
import java.util.UUID;

/** A code was sent; the verification it can be entered at. */
public record CodeSent(UUID verificationId, Instant expiresAt) {}
