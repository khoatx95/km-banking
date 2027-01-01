package com.kbi.document.adapter.in.web;

import com.kbi.document.domain.StoredFile;
import java.time.Instant;
import java.util.UUID;

/** What the service knows of a file. */
record FileResponse(
    UUID fileId, String kind, String contentType, String sha256, long size, Instant uploadedAt) {
  static FileResponse of(StoredFile file) {
    return new FileResponse(
        file.fileId(),
        file.kind().name(),
        file.mediaType().value(),
        file.digest(),
        file.size(),
        file.uploadedAt());
  }
}
