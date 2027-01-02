package com.kbi.bff.domain;

import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The reason codes the app may see (PRD-004 FR-009). A code that is not listed, also a new one of
 * an owner, becomes the general one, so no internal detail reaches the app.
 */
public final class Reasons {
  /** The code for a refusal without a listed reason. */
  public static final String GENERAL = "REFUSED";

  private static final Set<String> LISTED =
      Set.of(
          "APPLICATION_OPEN",
          "BAD_CONTENT",
          "BUSY",
          "CHALLENGE_SPENT",
          "CLOSED",
          "CODE_EXPIRED",
          "CODE_WRONG",
          "DATA_REFUSED",
          "DEVICE_CONFLICT",
          "KEY_REUSED",
          "NEW_APPLICATIONS_OFF",
          "NOT_READY",
          "NO_ACCOUNT",
          "NOT_ALLOWED_NOW",
          "NOT_VERIFIED",
          "NO_CONSENT",
          "OTHER_CONTENT",
          "PASSKEY_REFUSED",
          "PHONE_NOT_VERIFIED",
          "SIGNATURE_WRONG",
          "STEPS_MISSING",
          "TOO_MANY",
          "TOO_MANY_CODES",
          "UNAVAILABLE",
          "UNKNOWN");

  private Reasons() {}

  /** The listed code, or the general one. */
  public static String neutral(@Nullable String reason) {
    return reason != null && LISTED.contains(reason) ? reason : GENERAL;
  }
}
