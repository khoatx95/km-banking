package com.kbi.application.adapter.in.web;

import java.util.Objects;
import org.springframework.security.oauth2.jwt.Jwt;

/** What the controllers read from a request. */
final class Requests {
  /** The shape of an idempotency key. */
  static final String KEY = "[A-Za-z0-9._:-]{1,100}";

  private Requests() {}

  /** The service that calls: the client the token was issued to. */
  static String client(Jwt token) {
    return Objects.requireNonNull(token.getClaimAsString("azp"), "azp");
  }
}
