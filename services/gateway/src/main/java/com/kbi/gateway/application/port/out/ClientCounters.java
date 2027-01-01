package com.kbi.gateway.application.port.out;

import com.kbi.gateway.domain.ClientWindows;
import java.time.Instant;
import java.util.function.Function;

/** The windows of the clients. */
public interface ClientCounters {
  /** Changes the windows of one client; no other change of them runs at the same time. */
  <R> R update(String client, Instant now, Function<ClientWindows, R> change);
}
