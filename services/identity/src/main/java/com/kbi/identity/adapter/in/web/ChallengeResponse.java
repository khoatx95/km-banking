package com.kbi.identity.adapter.in.web;

import java.time.Instant;
import java.util.UUID;

/** A challenge to sign. */
record ChallengeResponse(UUID challengeId, String challenge, Instant expiresAt) {}
