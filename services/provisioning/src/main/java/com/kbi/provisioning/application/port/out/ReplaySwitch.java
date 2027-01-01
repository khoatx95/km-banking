package com.kbi.provisioning.application.port.out;

/** Starts processing the dead letters again. */
public interface ReplaySwitch {
  /** Starts the replay listener. */
  void start();
}
