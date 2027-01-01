package com.kbi.console.application.model;

import java.time.Instant;

/**
 * An outcome that a reviewer proposed and another has to confirm.
 *
 * @param outcome APPROVE, REJECT or MORE_INFORMATION
 * @param reason the reason from the list of review
 * @param byMe whether the person looking proposed it
 * @param proposedAt when
 */
public record Proposed(String outcome, String reason, boolean byMe, Instant proposedAt) {}
