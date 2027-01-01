package com.kbi.screening.application.port.out;

import com.kbi.screening.domain.Screening;

/** The events of screening. */
public interface Events {
  /** The result of a screening, as the answer to its command. */
  void screeningCompleted(Screening screening);
}
