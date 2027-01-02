package com.kbi.ekyc.domain;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What the app uploaded from the chip (DEC-047): the security object and the unchanged bytes of
 * each data group it read. Nothing in it counts until {@link ChipIntegrity} has compared the data
 * groups with the signed hashes.
 *
 * @param claimed the personal data as the file has it, not yet verified; absent when the data group
 *     that holds it is missing
 * @param dataGroups the bytes of each data group, by its number
 */
public record ChipFile(@Nullable ChipData claimed, Map<Integer, byte[]> dataGroups) {
  /** Keeps an unchangeable copy of the map. */
  public ChipFile {
    dataGroups = Map.copyOf(dataGroups);
  }

  /** Never prints the data of a person. */
  @Override
  public String toString() {
    return "ChipFile[redacted]";
  }
}
