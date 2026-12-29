package com.kbi.integration.adapter.out.provider.lane;

import java.time.Duration;

/**
 * When a circuit breaker opens and closes (PRD-002 FR-006).
 *
 * @param window the seconds of calls it looks at
 * @param minimumCalls the calls before it judges
 * @param failureRate the percentage of failures that opens it
 * @param openFor how long it stays open
 * @param trialCalls the successful calls that close it again
 */
public record BreakerSettings(
    Duration window, int minimumCalls, int failureRate, Duration openFor, int trialCalls) {}
