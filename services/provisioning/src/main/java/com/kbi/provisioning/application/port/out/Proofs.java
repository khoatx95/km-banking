package com.kbi.provisioning.application.port.out;

import com.kbi.provisioning.domain.Proof;
import java.time.Instant;
import java.util.UUID;

/** What the owners published about each application; an older event never replaces a newer one. */
public interface Proofs {
  /** A decision of the rules. */
  void decided(UUID applicationId, Proof.Decision decision);

  /** An answer of the reviewers. */
  void reviewed(UUID applicationId, Proof.Review review);

  /** A signature of the terms. */
  void signed(UUID applicationId, String termsDigest, Instant at);

  /** A voided signature. */
  void voided(UUID applicationId, Instant at);

  /** Everything known about the application. */
  Proof of(UUID applicationId);
}
