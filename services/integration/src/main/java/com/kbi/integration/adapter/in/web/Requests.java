package com.kbi.integration.adapter.in.web;

import com.kbi.integration.application.model.CallerRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** What the controllers read from a request. */
final class Requests {
  /** The shape of a reference. */
  static final String KEY = "[A-Za-z0-9._:-]{1,100}";

  /** A line of text: no control characters, so that it cannot add a header or a line. */
  static final String LINE = "[^\\p{Cc}]+";

  private Requests() {}

  /** The body of every operation. */
  record CallBody<T>(
      @NotNull UUID applicationId,
      @NotNull @Pattern(regexp = KEY) String reference,
      @NotNull @Valid T data) {
    /** The request of the service that calls: the client its token was issued to. */
    CallerRequest from(Jwt token) {
      return new CallerRequest(
          Objects.requireNonNull(token.getClaimAsString("azp"), "azp"), applicationId, reference);
    }
  }

  /** The body of an operation without data of its own. */
  record PlainCallBody(
      @NotNull UUID applicationId, @NotNull @Pattern(regexp = KEY) String reference) {
    CallerRequest from(Jwt token) {
      return new CallerRequest(
          Objects.requireNonNull(token.getClaimAsString("azp"), "azp"), applicationId, reference);
    }
  }
}
