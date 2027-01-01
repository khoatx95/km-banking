package com.kbi.review.application.model;

/** The bytes of one opened file. Not a record, so that the bytes are never printed or shared. */
public final class Content {
  private final String contentType;
  private final byte[] bytes;

  /** Keeps a copy of the bytes. */
  public Content(String contentType, byte[] bytes) {
    this.contentType = contentType;
    this.bytes = bytes.clone();
  }

  /** The type of the file. */
  public String contentType() {
    return contentType;
  }

  /** A copy of the bytes. */
  public byte[] bytes() {
    return bytes.clone();
  }
}
