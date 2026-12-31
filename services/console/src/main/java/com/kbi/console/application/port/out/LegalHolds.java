package com.kbi.console.application.port.out;

import com.kbi.console.application.model.Hold;
import com.kbi.console.application.model.HoldRequest;
import com.kbi.console.application.model.Page;
import com.kbi.console.domain.HoldStatus;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The legal holds of audit, called with the token of the person. */
public interface LegalHolds {
  /** The requests in the state. */
  Page<Hold> list(String token, HoldStatus status, @Nullable String cursor);

  /** Asks to place or to lift a hold. */
  void request(String token, HoldRequest request);

  /** Confirms a request. */
  void confirm(String token, UUID requestId);
}
