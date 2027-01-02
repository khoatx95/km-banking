package com.kbi.document.adapter.in.web;

import com.kbi.document.application.port.in.RecoveryFileUseCase;
import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

/** The captures of a recovery, and their list for the services that read them. */
@RestController
@RequestMapping("/v1/recoveries/{recoveryId}/files")
class RecoveryFileController {
  private final RecoveryFileUseCase files;

  RecoveryFileController(RecoveryFileUseCase files) {
    this.files = files;
  }

  @PutMapping(
      path = "/{fileId}",
      consumes = {"image/jpeg", "image/png", "application/json"})
  FileResponse upload(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID recoveryId,
      @PathVariable UUID fileId,
      @RequestParam FileKind kind,
      @RequestBody byte[] content) {
    // The recovery token names one recovery; any other is as if it did not exist (SAD-005).
    if (!recoveryId.toString().equals(token.getClaimAsString("rec"))) {
      throw new RefusedException(Refusal.UNKNOWN);
    }
    return FileResponse.of(files.upload(recoveryId, fileId, kind, content));
  }

  @GetMapping
  FileController.FileList files(
      @PathVariable UUID recoveryId,
      @RequestParam(required = false) @Nullable UUID cursor,
      @RequestParam(defaultValue = "100") @Min(1) @Max(100) int limit) {
    return FileController.FileList.of(files.files(recoveryId), cursor, limit);
  }
}
