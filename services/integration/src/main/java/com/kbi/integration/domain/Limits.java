package com.kbi.integration.domain;

import java.time.Duration;

/**
 * How long and how often a provider is called.
 *
 * @param attemptLimit the limit of one attempt
 * @param attempts the most attempts
 * @param totalLimit the limit over every attempt and the waiting between them
 * @param concurrency the most calls at the same time
 */
public record Limits(Duration attemptLimit, int attempts, Duration totalLimit, int concurrency) {}
