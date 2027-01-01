package com.kbi.document.application.port.out;

import com.kbi.document.application.model.DataKey;

/** The service that holds the wrapping key; it never leaves it (DEC-017 Q2). */
public interface KeyService {
  /** A new data key, in clear and wrapped. */
  DataKey newKey();

  /** The data key in clear. */
  byte[] unwrap(String wrapped);
}
