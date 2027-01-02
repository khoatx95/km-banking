package com.kbi.identity.application.port.out;

import com.kbi.identity.domain.Verification;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The codes sent to phone numbers. */
public interface Verifications {
  /** Holds back other sends to the number until the transaction ends. */
  void lockNumber(String numberHash);

  /** How many codes were sent to the number since the time. */
  int sentSince(String numberHash, Instant since);

  /** Stores a new verification with the code that still has to be sent. */
  void add(Verification verification, String numberHash, String phoneNumber, String code);

  /** The verification, locked until the end of the transaction. */
  Optional<Verification> lock(UUID verificationId);

  /** Counts a wrong entry. */
  void failed(UUID verificationId);

  /** Records the confirmation, and the customer of the number when there is one. */
  void confirmed(UUID verificationId, @Nullable UUID subjectId, Instant at);

  /** Deletes the verifications made before the time. */
  void forgetBefore(Instant time);
}
