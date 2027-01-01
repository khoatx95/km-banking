package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.PendingCode;

/** Sends text messages through the integration service. */
public interface SmsGateway {
  /** Sends the code; a repeat with the same verification reaches the provider once. */
  void sendCode(PendingCode code);
}
