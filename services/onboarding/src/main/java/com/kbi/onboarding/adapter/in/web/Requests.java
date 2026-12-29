package com.kbi.onboarding.adapter.in.web;

import com.kbi.onboarding.domain.UnknownApplicationException;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** What the controllers read from a request. */
final class Requests {
  /** The shape of an idempotency key. */
  static final String KEY = "[A-Za-z0-9._:-]{1,100}";

  private Requests() {}

  /** The step token names one application; any other is as if it did not exist (PRD-001 FR-012). */
  static void owned(Jwt token, UUID applicationId) {
    if (!applicationId.toString().equals(token.getClaimAsString("app"))) {
      throw new UnknownApplicationException();
    }
  }
}
