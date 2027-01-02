package com.kbi.ekyc.domain;

import java.util.Map;

/**
 * The hashes that an authentic security object signs.
 *
 * @param algorithm the name of the hash algorithm
 * @param dataGroups the hash of each data group in lower-case hexadecimal, by its number
 */
public record SignedHashes(String algorithm, Map<Integer, String> dataGroups) {
  /** Keeps an unchangeable copy of the hashes. */
  public SignedHashes {
    dataGroups = Map.copyOf(dataGroups);
  }
}
