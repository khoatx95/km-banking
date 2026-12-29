package com.kbi.document.application.model;

import java.util.UUID;

/** What a grant is asked for. */
public record GrantRequest(UUID applicationId, UUID fileId, String reader, String purpose) {}
