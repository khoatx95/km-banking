package com.kbi.gateway.application.port.in;

import java.time.Duration;
import java.util.Optional;

/** Decides whether a client address may send one more request (PRD-004 FR-003). */
public interface AdmitRequestUseCase {
  /**
   * Admits the request, or says how long the client has to wait.
   *
   * @param address the address of the connection
   * @param password whether the request asks for a one-time password
   * @return empty when admitted
   */
  Optional<Duration> admit(String address, boolean password);
}
