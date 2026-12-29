package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.domain.Adapter;
import com.kbi.integration.domain.Limits;
import com.kbi.integration.domain.Operation;
import java.util.Map;

/**
 * The limits of every lane.
 *
 * @param limits the limits of each operation
 * @param ratePerSecond the agreed request rate of each adapter's provider
 * @param breaker when the breakers open and close
 */
public record LaneSettings(
    Map<Operation, Limits> limits, Map<Adapter, Integer> ratePerSecond, BreakerSettings breaker) {
  /** Keeps unchangeable copies. */
  public LaneSettings {
    limits = Map.copyOf(limits);
    ratePerSecond = Map.copyOf(ratePerSecond);
  }
}
