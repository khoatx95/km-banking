package com.kbi.identity.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** The phone verification that proves who asks. */
record VerificationBody(@NotNull UUID verificationId) {}
