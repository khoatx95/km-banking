package com.kbi.document.application.port.out;

import com.kbi.document.application.model.StartedSigning;
import java.util.Optional;
import java.util.UUID;

/**
 * The e-signature operations of the integration service (PRD-002). Empty when it cannot be used.
 */
public interface SignatureGateway {
  /** Starts the signing of the document with the digest by the named person. */
  Optional<StartedSigning> start(UUID applicationId, String reference, String digest, String name);

  /** The evidence of the signature, as JSON. */
  Optional<byte[]> evidence(UUID applicationId, String reference, String signingReference);
}
