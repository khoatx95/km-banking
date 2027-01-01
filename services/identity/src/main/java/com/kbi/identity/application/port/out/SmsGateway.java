package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.PendingCode;

/** Sends text messages through the integration service. */
public interface SmsGateway {
  /** Sends the code; a repeat reaches the provider only when it did not get the earlier one. */
  void sendCode(PendingCode code);
}
