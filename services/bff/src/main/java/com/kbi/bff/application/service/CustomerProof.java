package com.kbi.bff.application.service;

import com.kbi.bff.domain.Refusal;
import com.kbi.bff.domain.RefusedException;
import org.jspecify.annotations.Nullable;

/** A customer step needs a step token; whether it is a good one, the owner decides. */
final class CustomerProof {
  private static final String SCHEME = "Bearer ";

  private CustomerProof() {}

  static String require(@Nullable String authorization) {
    if (authorization == null
        || !authorization.regionMatches(true, 0, SCHEME, 0, SCHEME.length())
        || authorization.substring(SCHEME.length()).isBlank()) {
      throw new RefusedException(Refusal.NO_STEP_TOKEN);
    }
    return authorization;
  }
}
