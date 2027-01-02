package com.kbi.document.application.model;

import java.util.UUID;

/** What identity says of a recovery. */
public record RecoveryView(UUID applicationId, String status, boolean consentRecorded) {}
