package com.kbi.bff.domain;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * One approved consent text.
 *
 * @param purpose what it is for
 * @param version its version, which the app sends with the consent
 * @param approver who approved it
 * @param approvedAt when
 * @param text the words
 */
public record ConsentText(
    ConsentPurpose purpose, String version, String approver, Instant approvedAt, String text) {

  /** A text without a recorded approval is refused (SAD-004 Texts). */
  public ConsentText {
    if (version.isBlank() || approver.isBlank() || text.isBlank()) {
      throw new IllegalStateException("a consent text needs a version, an approver and words");
    }
  }

  /** The SHA-256 of the text, in hexadecimal (PRD-004 FR-008). */
  public String digest() {
    return Terms.sha256(text.getBytes(StandardCharsets.UTF_8));
  }
}
