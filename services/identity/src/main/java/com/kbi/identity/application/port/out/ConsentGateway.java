package com.kbi.identity.application.port.out;

import java.util.UUID;

/** The consents that application records. */
public interface ConsentGateway {
  /** Records the consent to one recovery and returns its ID. */
  UUID recoveryConsent(UUID applicationId, UUID recoveryId, String textVersion, String requestKey);
}
