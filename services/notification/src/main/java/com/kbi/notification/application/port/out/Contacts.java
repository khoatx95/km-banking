package com.kbi.notification.application.port.out;

import java.util.Optional;
import java.util.UUID;

/**
 * The contacts of a customer, read for one message and never stored. A contact that cannot be read
 * now is refused as unavailable.
 */
public interface Contacts {
  /** The verified phone number, if the application has one. */
  Optional<String> phone(UUID applicationId);

  /** The email address, if the customer gave one. */
  Optional<String> email(UUID applicationId);
}
