package com.kbi.identity.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

record RecoveryConsentBody(@NotNull @Pattern(regexp = "[A-Za-z0-9_.-]{1,40}") String textVersion) {}
