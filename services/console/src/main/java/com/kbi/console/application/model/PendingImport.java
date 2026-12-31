package com.kbi.console.application.model;

import java.time.Instant;
import java.util.UUID;

/**
 * A proposed blocklist that waits for its approval. It holds numbers of entries only.
 *
 * @param importId the proposal
 * @param proposedBy the subject of who proposed it
 * @param proposedAt when
 * @param entries how many numbers it holds
 * @param additions how many of them the list in force does not hold
 * @param removals how many of the list in force it does not hold
 */
public record PendingImport(
    UUID importId,
    String proposedBy,
    Instant proposedAt,
    int entries,
    int additions,
    int removals) {}
