package com.kbi.onboarding.application.port.in;

import com.kbi.onboarding.application.model.Answer;
import com.kbi.onboarding.application.model.Delivery;

/** The results of the commands, each event applied once (PRD-001 FR-007). */
public interface ResultUseCase {
  /** Applies the result, or records why it has no effect. */
  void receive(Delivery delivery, Answer answer);
}
