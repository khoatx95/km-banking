package com.kbi.application.application.service;

import com.kbi.application.application.model.EarlierRequest;
import com.kbi.application.application.port.out.ApplicationRecords;
import com.kbi.application.application.port.out.Fingerprints;
import com.kbi.application.application.port.out.RequestKeys;
import com.kbi.application.application.port.out.UnitOfWork;
import com.kbi.application.domain.KeyReusedException;
import com.kbi.application.domain.UnknownApplicationException;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Runs a change once for each idempotency key. The application is locked first, so two requests
 * with the same key cannot both run.
 */
public class Keyed {
  private final UnitOfWork unitOfWork;
  private final ApplicationRecords records;
  private final RequestKeys keys;
  private final Fingerprints fingerprints;

  /** Creates the keyed runner from its collaborators. */
  public Keyed(
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      RequestKeys keys,
      Fingerprints fingerprints) {
    this.unitOfWork = unitOfWork;
    this.records = records;
    this.keys = keys;
    this.fingerprints = fingerprints;
  }

  /**
   * The result of the earlier request with this key, or of running the change now.
   *
   * @param request what was asked, in a stable form
   * @param replay finds the earlier result again from its reference
   * @param change makes the change and names its result
   */
  <T> T once(
      UUID applicationId,
      String key,
      String request,
      Function<String, T> replay,
      Supplier<Outcome<T>> change) {
    String fingerprint = fingerprints.of(request);
    return unitOfWork.execute(() -> {
      if (records.lock(applicationId)) {
        throw new UnknownApplicationException();
      }
      var earlier = keys.find(applicationId, key);
      if (earlier.isPresent()) {
        if (!earlier.get().fingerprint().equals(fingerprint)) {
          throw new KeyReusedException();
        }
        return replay.apply(earlier.get().result());
      }
      Outcome<T> outcome = change.get();
      keys.keep(applicationId, key, new EarlierRequest(fingerprint, outcome.reference()));
      return outcome.value();
    });
  }

  /** A result and the reference by which it can be found again. */
  record Outcome<T>(T value, String reference) {}
}
