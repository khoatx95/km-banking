package com.kbi.bff.domain;

/**
 * What the app says that the customer agreed to.
 *
 * @param purpose what for
 * @param version the version of the text that was shown
 */
public record ConsentChoice(ConsentPurpose purpose, String version) {
  /** Whether it names this text. */
  public boolean names(ConsentText text) {
    return text.purpose() == purpose && text.version().equals(version);
  }
}
