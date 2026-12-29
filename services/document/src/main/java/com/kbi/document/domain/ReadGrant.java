package com.kbi.document.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * The right of one reader to read one file once, within 60 seconds and for a stated purpose
 * (PRD-001 FR-021).
 */
public record ReadGrant(
    UUID applicationId, UUID fileId, String reader, String purpose, Instant expiresAt) {
  /** How long a grant may be used. */
  public static final Duration LIFETIME = Duration.ofSeconds(60);

  /**
   * Whom each service may name as the reader: itself, and ekyc the adapter that calls its vendor.
   */
  public static boolean mayName(String issuer, String reader) {
    return switch (issuer) {
      case "ekyc" -> Set.of("ekyc", "integration").contains(reader);
      case "review" -> "review".equals(reader);
      default -> false;
    };
  }
}
