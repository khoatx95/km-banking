package com.kbi.identity.application.service;

import com.kbi.identity.application.model.CodeSent;
import com.kbi.identity.application.port.in.PhoneUseCase;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.port.out.Verifications;
import com.kbi.identity.domain.OtpPolicy;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import com.kbi.identity.domain.Verification;
import com.kbi.identity.domain.VerificationPurpose;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** One-time passwords: at most five a number and hour, five wrong entries, three minutes. */
public class PhoneService implements PhoneUseCase {
  private final UnitOfWork unitOfWork;
  private final Verifications verifications;
  private final Subjects subjects;
  private final OneTimeSecrets secrets;
  private final Signals signals;
  private final Clock clock;

  /** Creates the phone service from its collaborators. */
  public PhoneService(
      UnitOfWork unitOfWork,
      Verifications verifications,
      Subjects subjects,
      OneTimeSecrets secrets,
      Signals signals,
      Clock clock) {
    this.unitOfWork = unitOfWork;
    this.verifications = verifications;
    this.subjects = subjects;
    this.secrets = secrets;
    this.signals = signals;
    this.clock = clock;
  }

  @Override
  public CodeSent send(String phoneNumber, VerificationPurpose purpose) {
    String number = secrets.hash("number:" + phoneNumber);
    UUID id = UUID.randomUUID();
    String code = secrets.code();
    Instant expires = clock.instant().plus(OtpPolicy.LIFETIME);
    boolean accepted =
        unitOfWork.execute(() -> {
          // The lock makes the count and the new row one step for this number.
          verifications.lockNumber(number);
          Instant since = clock.instant().minus(OtpPolicy.WINDOW);
          if (verifications.sentSince(number, since) >= OtpPolicy.MAX_SENDS) {
            return false;
          }
          var verification =
              new Verification(id, hashOf(id, code), expires, 0, null, null, purpose);
          verifications.add(verification, number, phoneNumber, code);
          return true;
        });
    if (!accepted) {
      signals.codeLimited();
      throw new RefusedException(Refusal.TOO_MANY_CODES);
    }
    signals.codeRequested();
    return new CodeSent(id, expires);
  }

  @Override
  public void confirm(UUID verificationId, String code, VerificationPurpose purpose) {
    Optional<Refusal> refused =
        unitOfWork.execute(() -> check(verificationId, hashOf(verificationId, code), purpose));
    // Thrown after the commit, so that a wrong entry stays counted.
    refused.ifPresent(reason -> {
      throw new RefusedException(reason);
    });
  }

  @Override
  public UUID subjectOf(UUID verificationId) {
    return unitOfWork
        .execute(() -> verifications.lock(verificationId))
        .filter(verification -> verification.purpose() == VerificationPurpose.ONBOARDING)
        .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN))
        .customer(clock.instant());
  }

  private Optional<Refusal> check(UUID verificationId, String hash, VerificationPurpose purpose) {
    Verification verification =
        verifications
            .lock(verificationId)
            .filter(found -> found.purpose() == purpose)
            .orElseThrow(() -> new RefusedException(Refusal.UNKNOWN));
    try {
      verification.check(hash, clock.instant());
    } catch (RefusedException refused) {
      if (refused.refusal() == Refusal.CODE_WRONG) {
        verifications.failed(verificationId);
      }
      return Optional.of(refused.refusal());
    }
    if (verification.confirmedAt() == null) {
      // A number that is not known becomes a customer only when it starts an onboarding.
      var subject =
          purpose == VerificationPurpose.ONBOARDING
              ? subjects.subjectOfVerification(verificationId)
              : subjects.knownSubjectOfVerification(verificationId).orElse(null);
      verifications.confirmed(verificationId, subject, clock.instant());
    }
    return Optional.empty();
  }

  /** The same code of two verifications has two hashes. */
  private String hashOf(UUID verificationId, String code) {
    return secrets.hash(verificationId + ":" + code);
  }
}
