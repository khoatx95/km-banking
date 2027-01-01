package com.kbi.identity.application.port.in;

import java.util.Map;

/** The keys that the other services check step tokens with. */
public interface PublicKeysUseCase {
  /** The key set with public keys only, as a JSON Web Key Set. */
  Map<String, Object> keySet();
}
