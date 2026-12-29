package com.kbi.audit.application.port.in;

/** Signs the latest hash once a day (FR-018). */
public interface SignChainUseCase {
  /** Signs the head of the chain unless today is already signed. */
  void signToday();
}
