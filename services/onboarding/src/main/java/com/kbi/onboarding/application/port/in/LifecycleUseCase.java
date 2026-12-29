package com.kbi.onboarding.application.port.in;

import com.kbi.onboarding.application.model.Answer;
import com.kbi.onboarding.application.model.Delivery;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The closing of accounts and legal holds, from which erasure follows (PRD-003 FR-022). */
public interface LifecycleUseCase {
  /** The account was closed; the answer of a closure command, when the event answers one. */
  void accountClosed(Delivery delivery, LocalDate closedOn, @Nullable Answer answer);

  /** A legal hold was placed or lifted. */
  void legalHoldChanged(Delivery delivery, UUID requestId, boolean placed);
}
