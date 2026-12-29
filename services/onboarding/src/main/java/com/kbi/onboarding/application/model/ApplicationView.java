package com.kbi.onboarding.application.model;

import com.kbi.onboarding.domain.NextAction;
import com.kbi.onboarding.domain.Workflow;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What a customer sees of an application (PRD-001 FR-008). */
public record ApplicationView(
    UUID applicationId, String status, String nextAction, @Nullable String reasonCode) {
  /** The view of the workflow. */
  public static ApplicationView of(Workflow workflow) {
    return new ApplicationView(
        workflow.id(), workflow.status().name(), NextAction.of(workflow).name(), workflow.reason());
  }
}
