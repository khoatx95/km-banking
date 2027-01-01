package com.kbi.onboarding.application.port.out;

import com.kbi.onboarding.domain.Step;
import com.kbi.onboarding.domain.Terms;
import com.kbi.onboarding.domain.Workflow;
import java.util.UUID;

/** The commands and status changes, written with the transaction that caused them. */
public interface Events {
  /** Sends the command of the step; sending it again uses the same command ID. */
  void command(Workflow workflow, Step step, UUID commandId, Terms terms);

  /** Says that the status changed. */
  void statusChanged(Workflow workflow);
}
