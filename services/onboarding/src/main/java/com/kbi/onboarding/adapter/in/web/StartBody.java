package com.kbi.onboarding.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record StartBody(
    @NotNull UUID phoneVerificationId,
    @NotNull @Pattern(regexp = "[A-Za-z0-9+/]{40,600}={0,2}") String deviceKey,
    @Nullable Boolean replaceOpenApplication) {}
