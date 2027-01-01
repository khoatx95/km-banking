package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.EarlierStep;
import com.kbi.onboarding.application.port.out.Fingerprints;
import com.kbi.onboarding.application.port.out.StepRequests;
import com.kbi.onboarding.domain.Refusal;
import com.kbi.onboarding.domain.RefusedException;
import java.util.Optional;
import java.util.UUID;

/** The same key with the same content returns the first response (PRD-001 FR-004). */
public class Keyed {
  private final StepRequests requests;
  private final Fingerprints fingerprints;

  /** Creates the guard of idempotency keys. */
  public Keyed(StepRequests requests, Fingerprints fingerprints) {
    this.requests = requests;
    this.fingerprints = fingerprints;
  }

  /** The first response to the key, refusing a key that was used for other content. */
  Optional<ApplicationView> earlier(UUID scope, String key, String content) {
    Optional<EarlierStep> found = requests.find(scope, key);
    if (found.isPresent() && !found.get().fingerprint().equals(fingerprints.of(content))) {
      throw new RefusedException(Refusal.KEY_REUSED);
    }
    return found.map(EarlierStep::response);
  }

  /** Remembers the response. */
  ApplicationView keep(UUID scope, String key, String content, ApplicationView response) {
    requests.keep(scope, key, new EarlierStep(fingerprints.of(content), response));
    return response;
  }

  /** A key for a call to another service, which is the same when the step is repeated. */
  String downstream(UUID applicationId, String key) {
    return fingerprints.of(applicationId + " " + key);
  }
}
