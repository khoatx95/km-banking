package com.kbi.integration.application.port.in;

/** Operations that a stopped process left running. */
public interface ResolveStaleUseCase {
  /** Marks them as unknown; returns how many. */
  int resolveStale();
}
