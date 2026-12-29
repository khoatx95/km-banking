package com.kbi.onboarding.adapter.in.web;

import java.time.Instant;
import java.util.UUID;

record CodeSentResponse(UUID verificationId, Instant expiresAt) {}
