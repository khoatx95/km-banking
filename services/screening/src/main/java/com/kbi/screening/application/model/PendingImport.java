package com.kbi.screening.application.model;

import java.time.Instant;
import java.util.UUID;

/**
 * A blocklist that waits for its second person, as numbers of entries: it names nobody who is
 * listed.
 *
 * @param importId the import
 * @param version its number, which orders the waiting list
 * @param proposedBy who proposed it
 * @param proposedAt when
 * @param entries how many numbers it holds
 * @param additions how many of them the list in force does not hold
 * @param removals how many numbers of the list in force it does not hold
 */
public record PendingImport(
    UUID importId,
    long version,
    String proposedBy,
    Instant proposedAt,
    long entries,
    long additions,
    long removals) {}
