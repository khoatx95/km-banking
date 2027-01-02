package com.kbi.identity.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

record RecoveryStartBody(
    @NotNull UUID verificationId,
    @NotNull @Pattern(regexp = "[A-Za-z0-9+/]{40,1000}={0,2}") String deviceKey) {}
