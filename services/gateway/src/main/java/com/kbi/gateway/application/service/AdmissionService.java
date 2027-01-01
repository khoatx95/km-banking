package com.kbi.gateway.application.service;

import com.kbi.gateway.application.port.in.AdmitRequestUseCase;
import com.kbi.gateway.application.port.out.ClientCounters;
import com.kbi.gateway.domain.ClientKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** Counts the requests of each client address. */
public class AdmissionService implements AdmitRequestUseCase {
  private final ClientCounters counters;
  private final Clock clock;

  /** Creates the admission service from its collaborators. */
  public AdmissionService(ClientCounters counters, Clock clock) {
    this.counters = counters;
    this.clock = clock;
  }

  @Override
  public Optional<Duration> admit(String address, boolean password) {
    Instant now = clock.instant();
    return counters.update(ClientKey.of(address), now, windows -> windows.admit(now, password));
  }
}
