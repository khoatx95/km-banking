package com.kbi.application.application.port.out;

/** Recognizes a repeated request without keeping its content. */
public interface Fingerprints {
  /** A keyed digest of the text. */
  String of(String text);
}
