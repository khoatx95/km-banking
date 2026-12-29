package com.kbi.screening.application.port.out;

/** Keyed hashes, so that numbers can be compared without being stored. */
public interface Hashing {
  /** The hash of the value as lower case hexadecimal digits. */
  String hash(String value);
}
