package com.kbi.bff.application.service;

import com.kbi.bff.application.model.OwnerAnswer;
import com.kbi.bff.application.model.StepRequest;
import com.kbi.bff.application.port.in.RelayStepUseCase;
import com.kbi.bff.application.port.out.Owners;
import com.kbi.bff.domain.Refusal;
import com.kbi.bff.domain.RefusedException;
import com.kbi.bff.domain.Step;

/** Relays a step once, after it has seen that the request carries the proof the step needs. */
public class RelayService implements RelayStepUseCase {
  private final Owners owners;

  /** Creates the service. */
  public RelayService(Owners owners) {
    this.owners = owners;
  }

  @Override
  public OwnerAnswer relay(StepRequest request) {
    if (request.step().proof() == Step.Proof.CUSTOMER) {
      CustomerProof.require(request.authorization());
    } else if (request.authorization() != null) {
      // bff never uses its own token for a request that came with one (PRD-004 FR-005).
      throw new RefusedException(Refusal.TOKEN_NOT_TAKEN);
    }
    return owners.send(request);
  }
}
