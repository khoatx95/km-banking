package com.kbi.console.application.model;

import com.kbi.console.domain.HoldChange;
import com.kbi.console.domain.HoldReason;
import java.util.UUID;

/**
 * What a compliance person asks for.
 *
 * @param applicationId the application
 * @param change whether to place or to lift the hold
 * @param reasonCode why
 * @param caseReference the reference of the case
 */
public record HoldRequest(
    UUID applicationId, HoldChange change, HoldReason reasonCode, String caseReference) {}
