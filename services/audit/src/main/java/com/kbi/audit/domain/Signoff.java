package com.kbi.audit.domain;

import java.time.Instant;

/** A person, by token subject, and the time they acted. */
public record Signoff(String person, Instant at) {}
