package com.kbi.document.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the service knows of a file; the content is in the object store, encrypted. */
public record StoredFile(
    UUID fileId,
    UUID applicationId,
    FileKind kind,
    MediaType mediaType,
    String digest,
    long size,
    Instant uploadedAt,
    @Nullable UUID recoveryId) {
  /** Whether another upload under the same ID carries the same file. */
  public boolean sameContent(StoredFile other) {
    return applicationId.equals(other.applicationId)
        && Objects.equals(recoveryId, other.recoveryId)
        && kind == other.kind
        && digest.equals(other.digest);
  }
}
