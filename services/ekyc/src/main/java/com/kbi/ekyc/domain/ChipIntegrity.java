package com.kbi.ekyc.domain;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Whether the data of the chip is unchanged (PRD-001 FR-023, PRD-005 FR-011): every data group that
 * was uploaded has the signed hash, the groups with the portrait and the personal data are among
 * them, and the uploaded portrait file is the portrait of the chip.
 */
public final class ChipIntegrity {
  /** The data group with the portrait. */
  public static final int PORTRAIT_GROUP = 2;

  /** The data group with the personal data of the card holder. */
  public static final int PERSONAL_GROUP = 13;

  /** The reason of a capture whose data groups are missing or differ from the signed ones. */
  public static final String DATA_CHANGED = "chip-data-changed";

  /** The reason of a capture whose security object cannot be trusted. */
  public static final String NOT_AUTHENTIC = "chip-not-authentic";

  /** The reason of a capture whose portrait file is not the portrait of the chip. */
  public static final String PORTRAIT_DIFFERS = "portrait-not-from-chip";

  // SHA-1, which some older documents use, is not accepted.
  private static final Set<String> ALGORITHMS = Set.of("SHA-256", "SHA-384", "SHA-512");

  private ChipIntegrity() {}

  /**
   * Why the file cannot be used, or empty when it can.
   *
   * @param file what was uploaded from the chip
   * @param signed the hashes of the authentic security object
   * @param portraitSha256 the SHA-256 of the uploaded portrait file, in hexadecimal
   */
  public static Optional<String> problem(
      ChipFile file, SignedHashes signed, String portraitSha256) {
    if (!ALGORITHMS.contains(signed.algorithm())) {
      return Optional.of(NOT_AUTHENTIC);
    }
    Map<Integer, byte[]> groups = file.dataGroups();
    byte[] portrait = groups.get(PORTRAIT_GROUP);
    if (portrait == null || !groups.containsKey(PERSONAL_GROUP) || !unchanged(groups, signed)) {
      return Optional.of(DATA_CHANGED);
    }
    return digest("SHA-256", portrait).equals(portraitSha256)
        ? Optional.empty()
        : Optional.of(PORTRAIT_DIFFERS);
  }

  private static boolean unchanged(Map<Integer, byte[]> groups, SignedHashes signed) {
    return groups.entrySet().stream()
        .allMatch(group ->
            digest(signed.algorithm(), group.getValue())
                .equals(signed.dataGroups().get(group.getKey())));
  }

  private static String digest(String algorithm, byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(content));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(algorithm + " is not available", impossible);
    }
  }
}
