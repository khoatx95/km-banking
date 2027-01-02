package com.kbi.identity.adapter.in.web;

import java.time.Instant;
import java.util.UUID;

record OldDeviceChallengeResponse(
    UUID recoveryId, UUID challengeId, String challenge, Instant expiresAt) {}
