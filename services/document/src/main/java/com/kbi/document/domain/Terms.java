package com.kbi.document.domain;

import java.time.Instant;

/** One approved version of the terms: the exact bytes that the customer saw and signs. */
public final class Terms {
  private final String version;
  private final String digest;
  private final String approver;
  private final Instant approvedAt;
  private final byte[] content;

  /** A version without a recorded approval is refused (PRD-001 FR-041). */
  public Terms(String version, String digest, String approver, Instant approvedAt, byte[] content) {
    if (version.isBlank() || approver.isBlank() || content.length == 0) {
      throw new IllegalStateException("terms need a version, an approver and a text");
    }
    this.version = version;
    this.digest = digest;
    this.approver = approver;
    this.approvedAt = approvedAt;
    this.content = content.clone();
  }

  /** The version. */
  public String version() {
    return version;
  }

  /** The SHA-256 of the text, in hexadecimal. */
  public String digest() {
    return digest;
  }

  /** Who approved the version. */
  public String approver() {
    return approver;
  }

  /** When it was approved. */
  public Instant approvedAt() {
    return approvedAt;
  }

  /** The text. */
  public byte[] content() {
    return content.clone();
  }
}
