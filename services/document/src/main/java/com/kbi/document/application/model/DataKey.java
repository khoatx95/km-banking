package com.kbi.document.application.model;

/**
 * The data key of one application: in clear only while it is used, and wrapped by the key service
 * where it is kept.
 */
public final class DataKey {
  private final byte[] plain;
  private final String wrapped;

  /** The key in clear with its wrapped form. */
  public DataKey(byte[] plain, String wrapped) {
    this.plain = plain.clone();
    this.wrapped = wrapped;
  }

  /** The key in clear. */
  public byte[] plain() {
    return plain.clone();
  }

  /** The key as the key service wrapped it. */
  public String wrapped() {
    return wrapped;
  }
}
