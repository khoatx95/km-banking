package com.kbi.document.domain;

import java.time.Instant;
import java.util.UUID;

/** What the service knows of a file; the content is in the object store, encrypted. */
public record StoredFile(
    UUID fileId,
    UUID applicationId,
    FileKind kind,
    MediaType mediaType,
    String digest,
    long size,
    Instant uploadedAt) {
  /** Whether another upload under the same ID carries the same file. */
  public boolean sameContent(StoredFile other) {
    return applicationId.equals(other.applicationId)
        && kind == other.kind
        && digest.equals(other.digest);
  }
}
