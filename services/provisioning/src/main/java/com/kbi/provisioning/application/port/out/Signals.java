package com.kbi.provisioning.application.port.out;

/** The measurements of the service. */
public interface Signals {
  /** A try ended, with the outcome code. */
  void tried(String outcome);

  /** The tries of a command are used up. */
  void exhausted();

  /** The records of an application were closed. */
  void closed();

  /** The records of an application were erased. */
  void erased();
}
