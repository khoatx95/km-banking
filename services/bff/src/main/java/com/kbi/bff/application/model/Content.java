package com.kbi.bff.application.model;

import java.io.InputStream;
import org.jspecify.annotations.Nullable;

/**
 * The body of a request, passed on as it arrives and kept nowhere (PRD-004 FR-007, NFR-005).
 *
 * @param type its content type, as the app sent it
 * @param length its length in bytes
 * @param stream the bytes
 */
public record Content(@Nullable String type, long length, InputStream stream) {

  /** A request without a body. */
  public static Content none() {
    return new Content(null, 0, InputStream.nullInputStream());
  }
}
