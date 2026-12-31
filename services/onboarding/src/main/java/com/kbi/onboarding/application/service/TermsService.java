package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.StepRequest;
import com.kbi.onboarding.application.port.in.TermsUseCase;
import com.kbi.onboarding.domain.Terms;
import com.kbi.onboarding.domain.WorkflowEngine;
import java.util.UUID;

/** The terms of an application and their acceptance (PRD-004 FR-008, FR-010). */
public class TermsService implements TermsUseCase {
  private final StepFlow flow;
  private final WorkflowEngine engine;

  /** Creates the terms service. */
  public TermsService(StepFlow flow, WorkflowEngine engine) {
    this.flow = flow;
    this.engine = engine;
  }

  @Override
  public Terms toAccept(UUID applicationId) {
    return flow.workflow(applicationId).termsToSign(engine.terms());
  }

  @Override
  public ApplicationView accept(StepRequest request, Terms seen) {
    return flow.acceptance(request, workflow -> engine.accept(workflow, seen));
  }
}
