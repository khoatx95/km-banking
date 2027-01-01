package com.kbi.review.domain;

import java.time.Instant;

/**
 * The outcome one person proposes.
 *
 * @param reason why, which also names the outcome
 * @param proposer the subject of the person's token
 * @param proposedAt when
 */
public record Proposal(Reason reason, String proposer, Instant proposedAt) {}
