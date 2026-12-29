package com.kbi.document.domain;

/** What a stored file is. */
public enum FileKind {
  /** The front of the ID card, as an image. */
  ID_FRONT(ConsentPurpose.IDENTITY_DOCUMENT),
  /** The back of the ID card, as an image. */
  ID_BACK(ConsentPurpose.IDENTITY_DOCUMENT),
  /** The face of the applicant, as an image. */
  SELFIE(ConsentPurpose.BIOMETRIC),
  /** The portrait read from the chip, as an image. */
  PORTRAIT(ConsentPurpose.IDENTITY_DOCUMENT),
  /** The document number and the security object read from the chip. */
  CHIP(ConsentPurpose.IDENTITY_DOCUMENT),
  /** The terms as they were signed; written by the service only. */
  SIGNED_TERMS(null),
  /** The evidence of the signature; written by the service only. */
  SIGNATURE_EVIDENCE(null);

  private final @org.jspecify.annotations.Nullable ConsentPurpose consent;

  FileKind(@org.jspecify.annotations.Nullable ConsentPurpose consent) {
    this.consent = consent;
  }

  /**
   * The consent without which the applicant cannot upload it; empty for what the service writes.
   */
  public java.util.Optional<ConsentPurpose> consent() {
    return java.util.Optional.ofNullable(consent);
  }

  /** Whether a file of this kind may have this content (PRD-001 FR-020). */
  public boolean accepts(MediaType type) {
    return switch (this) {
      case ID_FRONT, ID_BACK, SELFIE, PORTRAIT -> type == MediaType.JPEG || type == MediaType.PNG;
      case CHIP, SIGNATURE_EVIDENCE -> type == MediaType.JSON;
      case SIGNED_TERMS -> type == MediaType.TEXT || type == MediaType.PDF;
    };
  }
}
