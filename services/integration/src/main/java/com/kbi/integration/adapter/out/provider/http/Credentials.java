package com.kbi.integration.adapter.out.provider.http;

import org.jspecify.annotations.Nullable;

/**
 * The two credential slots of an adapter. The next one is used when the provider refuses the
 * current one, so that replacing a credential fails no call (PRD-002 FR-012).
 */
public record Credentials(String current, @Nullable String next) {
  /** Never prints a credential. */
  @Override
  public String toString() {
    return "Credentials";
  }
}
