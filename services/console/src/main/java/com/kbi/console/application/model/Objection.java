package com.kbi.console.application.model;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * The objection to a recovery.
 *
 * @param source CUSTOMER with an earlier device, or SUPPORT for a caller
 * @param at when it was made
 * @param duringWait whether the wait had started
 * @param staff who at support recorded it
 */
public record Objection(String source, Instant at, boolean duringWait, @Nullable String staff) {}
