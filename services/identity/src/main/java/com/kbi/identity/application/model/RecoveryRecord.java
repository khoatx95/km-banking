package com.kbi.identity.application.model;

import com.kbi.identity.domain.RecoveryStatus;
import java.util.UUID;

/** What document needs to accept or serve the files of a recovery. */
public record RecoveryRecord(UUID applicationId, RecoveryStatus status, boolean consentRecorded) {}
