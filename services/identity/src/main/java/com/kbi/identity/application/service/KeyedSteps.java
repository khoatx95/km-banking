package com.kbi.identity.application.service;

import com.kbi.identity.application.model.EarlierStep;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.StepRequests;
import com.kbi.identity.domain.Refusal;
import com.kbi.identity.domain.RefusedException;
import java.util.Optional;
import java.util.UUID;

/** One response for each step and key (PRD-005 FR-027, the rules of PRD-001 FR-004). */
public class KeyedSteps {
  private final StepRequests requests;
  private final OneTimeSecrets secrets;

  /** Creates it from its collaborators. */
  public KeyedSteps(StepRequests requests, OneTimeSecrets secrets) {
    this.requests = requests;
    this.secrets = secrets;
  }

  /** The first response, if the key was used; another request under it is refused. */
  Optional<String> earlier(UUID scope, String key, String request) {
    Optional<EarlierStep> found = requests.find(scope, key);
    if (found.isPresent() && !found.get().fingerprint().equals(fingerprint(scope, request))) {
      throw new RefusedException(Refusal.KEY_REUSED);
    }
    return found.map(EarlierStep::response);
  }

  void keep(UUID scope, String key, String request, String response) {
    requests.keep(scope, key, new EarlierStep(fingerprint(scope, request), response));
  }

  /** A key for a call to another service, which is the same for every repeat of the step. */
  String downstream(UUID scope, String key) {
    return secrets.hash("downstream:" + scope + ":" + key);
  }

  private String fingerprint(UUID scope, String request) {
    return secrets.hash(scope + ":" + request);
  }
}
