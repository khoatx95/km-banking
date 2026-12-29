package com.kbi.application.application.port.out;

/** Starts processing the dead letters again. */
public interface ReplaySwitch {
  /** Starts the replay listener. */
  void start();
}
