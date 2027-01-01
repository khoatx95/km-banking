package com.kbi.identity.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** The challenge and the signature of the device key over its bytes. */
record SignatureBody(
    @NotNull UUID challengeId,
    @NotNull @Pattern(regexp = "[A-Za-z0-9+/]{40,200}={0,2}") String signature) {}
