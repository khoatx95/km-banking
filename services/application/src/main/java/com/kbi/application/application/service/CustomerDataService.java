package com.kbi.application.application.service;

import com.kbi.application.application.model.DataVersion;
import com.kbi.application.application.model.Page;
import com.kbi.application.application.model.Recorded;
import com.kbi.application.application.port.in.CustomerDataUseCase;
import com.kbi.application.application.port.out.ApplicationRecords;
import com.kbi.application.application.port.out.AuditTrail;
import com.kbi.application.application.port.out.ConsentRepository;
import com.kbi.application.application.port.out.CustomerDataRepository;
import com.kbi.application.application.port.out.Signals;
import com.kbi.application.application.port.out.UnitOfWork;
import com.kbi.application.domain.AuditFact;
import com.kbi.application.domain.CustomerData;
import com.kbi.application.domain.DataSource;
import com.kbi.application.domain.Field;
import com.kbi.application.domain.MissingConsentException;
import com.kbi.application.domain.UnknownApplicationException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Keeps each change of the customer data as a new version. */
public class CustomerDataService implements CustomerDataUseCase {
  private final Keyed keyed;
  private final UnitOfWork unitOfWork;
  private final ApplicationRecords records;
  private final ConsentRepository consents;
  private final CustomerDataRepository versions;
  private final AuditTrail audit;
  private final Signals signals;
  private final Clock clock;

  /** Creates the customer data service from its collaborators. */
  public CustomerDataService(
      Keyed keyed,
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      ConsentRepository consents,
      CustomerDataRepository versions,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    this.keyed = keyed;
    this.unitOfWork = unitOfWork;
    this.records = records;
    this.consents = consents;
    this.versions = versions;
    this.audit = audit;
    this.signals = signals;
    this.clock = clock;
  }

  @Override
  public Recorded<DataVersion> change(
      UUID applicationId,
      DataSource source,
      Map<Field, String> changes,
      String caller,
      String idempotencyKey) {
    Recorded<DataVersion> recorded =
        keyed.once(
            applicationId,
            idempotencyKey,
            request(source, changes),
            reference ->
                new Recorded<>(
                    versions.find(applicationId, Integer.parseInt(reference)).orElseThrow(), false),
            () -> apply(applicationId, source, changes, caller));
    if (recorded.created()) {
      signals.versionAdded(source);
    }
    return recorded;
  }

  private Keyed.Outcome<Recorded<DataVersion>> apply(
      UUID applicationId, DataSource source, Map<Field, String> changes, String caller) {
    if (!consents.consented(applicationId, source.requiredConsent())) {
      throw new MissingConsentException(source.requiredConsent());
    }
    var latest = versions.latest(applicationId);
    CustomerData known = latest.map(DataVersion::data).orElse(CustomerData.EMPTY);
    var next = known.with(source, changes);
    if (next.isEmpty()) {
      // Nothing changes. With no version yet there is nothing to show for it either.
      DataVersion unchanged = latest.orElseThrow(UnknownApplicationException::new);
      return new Keyed.Outcome<>(
          new Recorded<>(unchanged, false), Integer.toString(unchanged.version()));
    }
    DataVersion version =
        new DataVersion(
            applicationId,
            latest.map(DataVersion::version).orElse(0) + 1,
            source,
            next.get(),
            clock.instant().truncatedTo(ChronoUnit.MICROS),
            caller);
    versions.add(version);
    audit.write(
        new AuditFact(
            caller,
            "customer-data-changed",
            "COMPLETED",
            List.of(source.name()),
            "version-" + version.version()),
        applicationId);
    return new Keyed.Outcome<>(new Recorded<>(version, true), Integer.toString(version.version()));
  }

  @Override
  public DataVersion current(UUID applicationId, String reader) {
    return unitOfWork.execute(() -> {
      requireKept(applicationId);
      DataVersion latest =
          versions.latest(applicationId).orElseThrow(UnknownApplicationException::new);
      audit.write(AuditFact.done(reader, "customer-data-read"), applicationId);
      return latest;
    });
  }

  @Override
  public Page<DataVersion> versions(
      UUID applicationId, @Nullable String cursor, int limit, String reader) {
    int after = cursor == null ? 0 : Cursors.number(cursor);
    return unitOfWork.execute(() -> {
      requireKept(applicationId);
      List<DataVersion> found = versions.after(applicationId, after, limit + 1);
      if (!found.isEmpty()) {
        audit.write(AuditFact.done(reader, "customer-data-read"), applicationId);
      }
      return Cursors.page(found, limit, version -> Integer.toString(version.version()));
    });
  }

  private void requireKept(UUID applicationId) {
    if (records.erased(applicationId)) {
      throw new UnknownApplicationException();
    }
  }

  /** The request in a stable form: the same values in any order give the same text. */
  private static String request(DataSource source, Map<Field, String> changes) {
    StringBuilder text = new StringBuilder("data\n").append(source);
    new EnumMap<Field, String>(changes)
        .forEach((field, value) ->
            text.append('\n')
                .append(field.key())
                .append('=')
                .append(value.length())
                .append(':')
                .append(value));
    return text.toString();
  }
}
