package com.kbi.document.application.model;

import com.kbi.document.domain.MediaType;

/** The content of a file, decrypted and checked against its digest. */
public final class Download {
  private final MediaType mediaType;
  private final byte[] content;

  /** The file of the type with the content. */
  public Download(MediaType mediaType, byte[] content) {
    this.mediaType = mediaType;
    this.content = content.clone();
  }

  /** The type of the content. */
  public MediaType mediaType() {
    return mediaType;
  }

  /** The content. */
  public byte[] content() {
    return content.clone();
  }
}
