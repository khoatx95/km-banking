package com.kbi.console.application.model;

/** A file of an application, opened on purpose by the holder of its case. */
public final class OpenedFile {
  private final String contentType;
  private final byte[] bytes;

  /** Creates the file. */
  public OpenedFile(String contentType, byte[] bytes) {
    this.contentType = contentType;
    this.bytes = bytes.clone();
  }

  /** The type of its content. */
  public String contentType() {
    return contentType;
  }

  /** The content. */
  public byte[] bytes() {
    return bytes.clone();
  }
}
