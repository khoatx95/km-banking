package com.kbi.console.application.model;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An application that waits for an operator. It holds no data of the customer.
 *
 * @param applicationId the application
 * @param since since when it waits
 * @param reasonCode why, if a code says so
 */
public record Stopped(UUID applicationId, Instant since, @Nullable String reasonCode) {}
