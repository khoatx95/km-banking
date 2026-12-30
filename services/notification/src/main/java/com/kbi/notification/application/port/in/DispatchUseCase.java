package com.kbi.notification.application.port.in;

/** Sends what is due. */
public interface DispatchUseCase {
  /** Makes the tries that are due and returns how many. */
  int dispatchDue();
}
