package com.kbi.identity.adapter.out.crypto;

import java.util.Map;

/** Signs claims as a compact JWS. The configuration supplies it, as it owns the JWT library. */
public interface JwsSigner {
  /** The signed token of the claims; times are {@link java.time.Instant}. */
  String sign(Map<String, Object> claims);

  /** The public keys, as a JWK set. */
  Map<String, Object> publicKeys();
}
