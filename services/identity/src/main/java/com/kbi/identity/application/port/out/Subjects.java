package com.kbi.identity.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** One customer for each verified phone number. */
public interface Subjects {
  /** The customer of the number of the verification; a new one when the number is new. */
  UUID subjectOfVerification(UUID verificationId);

  /** The verified number of the customer. */
  Optional<String> phoneNumber(UUID subjectId);

  /** The customer of the number of the verification, when the number is known; none is made. */
  Optional<UUID> knownSubjectOfVerification(UUID verificationId);

  /** The customer of the number with this keyed hash. */
  Optional<UUID> byNumber(String numberHash);

  /**
   * Holds back other changes of the customer's credentials until the transaction ends. Every change
   * of a suspension or a credential takes this lock first (SAD-005 Data).
   */
  void lock(UUID subjectId);
}
