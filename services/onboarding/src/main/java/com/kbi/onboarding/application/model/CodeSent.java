package com.kbi.onboarding.application.model;

import java.time.Instant;
import java.util.UUID;

/** A one-time password was sent. */
public record CodeSent(UUID verificationId, Instant expiresAt) {}
