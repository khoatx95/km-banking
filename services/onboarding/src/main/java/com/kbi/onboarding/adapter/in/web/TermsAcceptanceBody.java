package com.kbi.onboarding.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

record TermsAcceptanceBody(
    @NotNull @Pattern(regexp = "[A-Za-z0-9_.-]{1,40}") String version,
    @NotNull @Pattern(regexp = "[0-9a-f]{64}") String digest) {}
