package com.kbi.identity.domain;

/** A reason to send a recovery to review whatever the checks say (SAD-005). */
public enum WarningSign {
  OTHER_DEVICE("other-device"),
  REPEATED("repeated"),
  EVERY_CASE("every-case");

  private final String code;

  WarningSign(String code) {
    this.code = code;
  }

  /** The reason code that the reviewer sees. */
  public String code() {
    return code;
  }
}
