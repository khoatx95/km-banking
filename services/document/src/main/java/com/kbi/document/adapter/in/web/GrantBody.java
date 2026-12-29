package com.kbi.document.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** Which file, who reads it and why. */
record GrantBody(
    @NotNull UUID applicationId,
    @NotNull UUID fileId,
    @NotNull @Pattern(regexp = "ekyc|integration|review") String reader,
    @NotNull @Pattern(regexp = "[a-z0-9-]{1,60}") String purpose) {}
