package com.kbi.bff.application.model;

import org.jspecify.annotations.Nullable;

/** A success of the service that owns a step, returned to the app as it is. */
public final class OwnerAnswer {
  private final int status;
  private final @Nullable String contentType;
  private final byte[] body;

  /** Creates the answer. */
  public OwnerAnswer(int status, @Nullable String contentType, byte[] body) {
    this.status = status;
    this.contentType = contentType;
    this.body = body.clone();
  }

  /** The HTTP status. */
  public int status() {
    return status;
  }

  /** The content type, when there is a body. */
  public @Nullable String contentType() {
    return contentType;
  }

  /** The body. */
  public byte[] body() {
    return body.clone();
  }
}
