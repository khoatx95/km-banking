package com.kbi.onboarding.application.model;

import com.kbi.onboarding.domain.Result;
import java.util.List;
import java.util.UUID;

/** The result of a command as it arrived: which command, what it says and its reason codes. */
public record Answer(UUID commandId, Result result, List<String> reasonCodes) {
  /** Keeps an unchangeable copy of the codes. */
  public Answer {
    reasonCodes = List.copyOf(reasonCodes);
  }
}
