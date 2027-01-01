package com.kbi.document.adapter.in.web;

import com.kbi.document.application.port.in.FileUseCase;
import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import com.kbi.document.domain.StoredFile;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The upload of the applicant, and the list of files for the services that read them. */
@RestController
@RequestMapping("/v1/applications/{applicationId}/files")
class FileController {
  private final FileUseCase files;

  FileController(FileUseCase files) {
    this.files = files;
  }

  record FileList(List<FileResponse> items, @Nullable UUID nextCursor) {
    /** The page after the cursor. An application holds at most 32 files, so they are cut here. */
    static FileList of(List<StoredFile> files, @Nullable UUID cursor, int limit) {
      int from = 0;
      if (cursor != null) {
        var ids = files.stream().map(StoredFile::fileId).toList();
        from = ids.contains(cursor) ? ids.indexOf(cursor) + 1 : ids.size();
      }
      int to = Math.min(files.size(), from + limit);
      return new FileList(
          files.subList(from, to).stream().map(FileResponse::of).toList(),
          to < files.size() ? files.get(to - 1).fileId() : null);
    }
  }

  @PutMapping(
      path = "/{fileId}",
      consumes = {"image/jpeg", "image/png", "application/json"})
  FileResponse upload(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID applicationId,
      @PathVariable UUID fileId,
      @RequestParam FileKind kind,
      @RequestBody byte[] content) {
    // The step token names one application; any other is as if it did not exist (PRD-001 FR-012).
    if (!applicationId.toString().equals(token.getClaimAsString("app"))) {
      throw new RefusedException(Refusal.UNKNOWN);
    }
    return FileResponse.of(files.upload(applicationId, fileId, kind, content));
  }

  @GetMapping
  FileList files(
      @PathVariable UUID applicationId,
      @RequestParam(required = false) @Nullable UUID cursor,
      @RequestParam(defaultValue = "100") @Min(1) @Max(100) int limit) {
    return FileList.of(files.files(applicationId), cursor, limit);
  }
}
