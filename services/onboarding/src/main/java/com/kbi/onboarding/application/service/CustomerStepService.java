package com.kbi.onboarding.application.service;

import com.kbi.onboarding.application.model.ApplicationView;
import com.kbi.onboarding.application.model.StepRequest;
import com.kbi.onboarding.application.port.in.CustomerStepUseCase;
import com.kbi.onboarding.application.port.out.CustomerDataGateway;
import com.kbi.onboarding.domain.Refusal;
import com.kbi.onboarding.domain.RefusedException;
import com.kbi.onboarding.domain.Steps;
import com.kbi.onboarding.domain.WorkflowEngine;
import com.kbi.onboarding.domain.WorkflowEvent;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** The steps a customer takes in the application (PRD-001 FR-004, FR-008, FR-009). */
public class CustomerStepService implements CustomerStepUseCase {
  private final StepFlow flow;
  private final CustomerDataGateway data;
  private final WorkflowEngine engine;

  /** Creates the customer step service. */
  public CustomerStepService(StepFlow flow, CustomerDataGateway data, WorkflowEngine engine) {
    this.flow = flow;
    this.data = data;
    this.engine = engine;
  }

  @Override
  public ApplicationView status(UUID applicationId) {
    return flow.view(applicationId);
  }

  @Override
  public ApplicationView consent(StepRequest request, String purpose, String textVersion) {
    if (!Steps.REQUIRED_CONSENTS.contains(purpose)) {
      throw new IllegalArgumentException("unknown purpose");
    }
    return flow.draftStep(
        request,
        "consent",
        key -> data.consent(request.applicationId(), purpose, textVersion, key),
        workflow -> workflow.with(workflow.steps().consented(purpose)));
  }

  @Override
  public ApplicationView enterData(StepRequest request, Map<String, String> values) {
    Map<String, String> ordered = new TreeMap<>(values);
    return flow.draftStep(
        request,
        "customer-data",
        key -> data.customerData(request.applicationId(), ordered, key),
        workflow -> workflow);
  }

  @Override
  public ApplicationView submit(StepRequest request) {
    return flow.transition(
        request,
        (workflow, now) -> {
          if (!workflow.steps().complete()) {
            throw new RefusedException(Refusal.STEPS_MISSING);
          }
          return engine.submit(workflow, now);
        });
  }

  @Override
  public ApplicationView cancel(StepRequest request) {
    return flow.transition(
        request, (workflow, now) -> engine.fire(workflow, WorkflowEvent.CUSTOMER_CANCELLED, now));
  }
}
