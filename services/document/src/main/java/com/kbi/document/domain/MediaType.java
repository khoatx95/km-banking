package com.kbi.document.domain;

import java.util.Arrays;
import java.util.Optional;

/** The type of a file, told from its content and never from what the sender says. */
public enum MediaType {
  /** A JPEG image. */
  JPEG("image/jpeg"),
  /** A PNG image. */
  PNG("image/png"),
  /** A JSON object. */
  JSON("application/json"),
  /** A PDF document. */
  PDF("application/pdf"),
  /** Plain text, which only the service writes. */
  TEXT("text/plain;charset=UTF-8");

  private static final byte[] JPEG_START = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
  private static final byte[] PNG_START = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
  private static final byte[] PDF_START = {'%', 'P', 'D', 'F', '-'};

  private final String value;

  MediaType(String value) {
    this.value = value;
  }

  /** The value of the Content-Type header. */
  public String value() {
    return value;
  }

  /** The type that the first bytes show; empty for any other content. */
  public static Optional<MediaType> of(byte[] content) {
    if (starts(content, JPEG_START)) {
      return Optional.of(JPEG);
    }
    if (starts(content, PNG_START)) {
      return Optional.of(PNG);
    }
    if (starts(content, PDF_START)) {
      return Optional.of(PDF);
    }
    boolean object = content.length > 1 && content[0] == '{' && content[content.length - 1] == '}';
    return object ? Optional.of(JSON) : Optional.empty();
  }

  private static boolean starts(byte[] content, byte[] start) {
    return content.length >= start.length
        && Arrays.equals(content, 0, start.length, start, 0, start.length);
  }
}
