package com.kbi.audit.domain;

import java.time.LocalDate;

/** The signed last hash of one day (FR-018). */
public record DailySignature(LocalDate date, long position, String hash, String signature) {
  /** The text the signature is made over. */
  public static String signedText(LocalDate date, long position, String hash) {
    return "kbi-audit|" + date + "|" + position + "|" + hash;
  }

  /** The text a signature of this day is made over. */
  public String signedText() {
    return signedText(date, position, hash);
  }
}
