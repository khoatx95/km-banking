package com.kbi.identity.application.port.in;

/** Sends the codes that wait, after the request that created them was answered. */
public interface SendCodesUseCase {
  /** Sends every waiting code once; returns how many were sent. */
  int sendDue();
}
