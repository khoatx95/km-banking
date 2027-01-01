package com.kbi.integration.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** The data of the electronic signature capability. */
public final class Signatures {
  private Signatures() {}

  /** What is signed: only the SHA-256 digest of the terms, in hexadecimal. */
  public record Request(String digest, String signerName) {}

  /** Which signing to read. */
  public record EvidenceRequest(String signingReference) {}

  /** The signature with its certificate chain and signing time. */
  public record Evidence(String signature, List<String> certificateChain, Instant signedAt) {
    /** Keeps an unchangeable copy. */
    public Evidence {
      Objects.requireNonNull(signature, "signature");
      Objects.requireNonNull(certificateChain, "certificateChain");
      Objects.requireNonNull(signedAt, "signedAt");
      certificateChain = List.copyOf(certificateChain);
    }
  }
}
