package com.kbi.bff.application.port.out;

/** What an operator has to see. */
public interface Signals {
  /** The text of the terms does not have the digest that is sent for signing. */
  void termsDiffer();
}
