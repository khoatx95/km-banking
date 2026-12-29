package com.kbi.identity.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** One customer for each verified phone number. */
public interface Subjects {
  /** The customer of the number of the verification; a new one when the number is new. */
  UUID subjectOfVerification(UUID verificationId);

  /** The verified number of the customer. */
  Optional<String> phoneNumber(UUID subjectId);
}
