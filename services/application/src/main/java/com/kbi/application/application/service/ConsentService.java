package com.kbi.application.application.service;

import com.kbi.application.application.model.Page;
import com.kbi.application.application.model.Recorded;
import com.kbi.application.application.port.in.ConsentUseCase;
import com.kbi.application.application.port.out.ApplicationRecords;
import com.kbi.application.application.port.out.AuditTrail;
import com.kbi.application.application.port.out.ConsentRepository;
import com.kbi.application.application.port.out.UnitOfWork;
import com.kbi.application.domain.AuditFact;
import com.kbi.application.domain.Consent;
import com.kbi.application.domain.ConsentPurpose;
import com.kbi.application.domain.InvalidValueException;
import com.kbi.application.domain.UnknownApplicationException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Records consent with its text version and time. */
public class ConsentService implements ConsentUseCase {
  private final Keyed keyed;
  private final UnitOfWork unitOfWork;
  private final ApplicationRecords records;
  private final ConsentRepository consents;
  private final AuditTrail audit;
  private final Clock clock;

  /** Creates the consent service from its collaborators. */
  public ConsentService(
      Keyed keyed,
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      ConsentRepository consents,
      AuditTrail audit,
      Clock clock) {
    this.keyed = keyed;
    this.unitOfWork = unitOfWork;
    this.records = records;
    this.consents = consents;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public Recorded<Consent> record(
      UUID applicationId,
      ConsentPurpose purpose,
      String textVersion,
      String caller,
      String idempotencyKey) {
    // A consent to a recovery names its recovery, which only identity knows.
    if (purpose == ConsentPurpose.RECOVERY) {
      throw new InvalidValueException("purpose");
    }
    return record(applicationId, purpose, textVersion, null, caller, idempotencyKey);
  }

  private Recorded<Consent> record(
      UUID applicationId,
      ConsentPurpose purpose,
      String textVersion,
      @Nullable UUID recoveryId,
      String caller,
      String idempotencyKey) {
    return keyed.once(
        applicationId,
        idempotencyKey,
        "consent\n" + purpose + "\n" + textVersion + (recoveryId == null ? "" : "\n" + recoveryId),
        reference ->
            new Recorded<>(
                consents.find(applicationId, UUID.fromString(reference)).orElseThrow(), false),
        () -> {
          var known = consents.find(applicationId, purpose, textVersion, recoveryId);
          if (known.isPresent()) {
            return new Keyed.Outcome<>(
                new Recorded<>(known.get(), false), known.get().id().toString());
          }
          Consent consent =
              new Consent(
                  UUID.randomUUID(),
                  applicationId,
                  purpose,
                  textVersion,
                  recoveryId,
                  clock.instant().truncatedTo(ChronoUnit.MICROS),
                  caller);
          consents.add(consent);
          audit.write(
              new AuditFact(
                  caller,
                  "consent-recorded",
                  "COMPLETED",
                  List.of(purpose.name()),
                  consent.id().toString()),
              applicationId);
          return new Keyed.Outcome<>(new Recorded<>(consent, true), consent.id().toString());
        });
  }

  @Override
  public Recorded<Consent> recordForRecovery(
      UUID applicationId,
      UUID recoveryId,
      String textVersion,
      String caller,
      String idempotencyKey) {
    return record(
        applicationId, ConsentPurpose.RECOVERY, textVersion, recoveryId, caller, idempotencyKey);
  }

  @Override
  public Page<Consent> list(UUID applicationId, @Nullable String cursor, int limit) {
    return unitOfWork.execute(() -> {
      if (records.erased(applicationId)) {
        throw new UnknownApplicationException();
      }
      UUID after = cursor == null ? null : Cursors.id(cursor);
      List<Consent> found = consents.page(applicationId, after, limit + 1);
      return Cursors.page(found, limit, consent -> consent.id().toString());
    });
  }
}
