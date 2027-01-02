package com.kbi.application.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** The recovery that the customer consents for, and the text they saw. */
record RecoveryConsentBody(
    @NotNull UUID recoveryId,
    @NotNull @Pattern(regexp = "[A-Za-z0-9_.-]{1,40}") String textVersion) {}
