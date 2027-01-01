package com.kbi.audit.domain;

import java.time.Instant;

/** An entry of the log: an event, its position and the hashes that link it (FR-018). */
public record ChainedEntry(
    long position, AuditEvent event, Instant recordedAt, String previousHash, String hash) {}
