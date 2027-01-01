package com.kbi.onboarding.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

record ConsentBody(
    @NotNull @Pattern(regexp = "DATA_PROCESSING|IDENTITY_DOCUMENT|BIOMETRIC|NATIONAL_ID_DATA")
        String purpose,
    @NotNull @Pattern(regexp = "[A-Za-z0-9_.-]{1,40}") String textVersion) {}
