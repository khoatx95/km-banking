package com.kbi.integration.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The definite answer of a provider, in the bank's terms.
 *
 * @param declined whether it is a business refusal
 * @param providerReference the provider's reference of the operation
 * @param result the capability's own result
 * @param reasonCodes neutral codes
 */
public record Answer<T>(
    boolean declined,
    @Nullable String providerReference,
    @Nullable T result,
    List<String> reasonCodes) {
  /** Keeps an unchangeable copy. */
  public Answer {
    reasonCodes = List.copyOf(reasonCodes);
  }
}
