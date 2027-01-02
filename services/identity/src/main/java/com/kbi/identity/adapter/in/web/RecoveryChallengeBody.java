package com.kbi.identity.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

record RecoveryChallengeBody(@NotNull @Pattern(regexp = "CONFIRM|OBJECT") String purpose) {}
