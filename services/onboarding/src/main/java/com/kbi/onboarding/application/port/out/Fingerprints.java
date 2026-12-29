package com.kbi.onboarding.application.port.out;

/** A digest that recognizes a repeated request or key without keeping it. */
public interface Fingerprints {
  /** The SHA-256 of the text, in hexadecimal. */
  String of(String text);
}
