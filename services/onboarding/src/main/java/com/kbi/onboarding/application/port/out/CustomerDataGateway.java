package com.kbi.onboarding.application.port.out;

import java.util.Map;
import java.util.UUID;

/** The application service, which keeps consent and customer data. */
public interface CustomerDataGateway {
  /** Records the consent; the key makes a repeat harmless. */
  void consent(UUID applicationId, String purpose, String textVersion, String key);

  /** Adds what the customer entered as a new version; the key makes a repeat harmless. */
  void customerData(UUID applicationId, Map<String, String> values, String key);
}
