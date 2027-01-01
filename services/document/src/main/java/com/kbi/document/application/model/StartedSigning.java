package com.kbi.document.application.model;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What integration answered to the start of a signing. */
public record StartedSigning(
    boolean accepted, UUID operationId, @Nullable String providerReference) {}
