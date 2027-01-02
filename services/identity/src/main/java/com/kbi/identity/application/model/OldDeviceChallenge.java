package com.kbi.identity.application.model;

import java.time.Instant;
import java.util.UUID;

/** A challenge for the old device, with the recovery that it signs for. */
public record OldDeviceChallenge(
    UUID recoveryId, UUID challengeId, String challenge, Instant expiresAt) {}
