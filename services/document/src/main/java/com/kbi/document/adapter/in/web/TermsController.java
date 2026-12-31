package com.kbi.document.adapter.in.web;

import com.kbi.document.application.port.in.ReadTermsUseCase;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The terms that the applicant reads before accepting them. */
@RestController
@RequestMapping("/v1/applications/{applicationId}/terms")
class TermsController {
  private static final MediaType TEXT = new MediaType("text", "plain", StandardCharsets.UTF_8);

  private final ReadTermsUseCase terms;

  TermsController(ReadTermsUseCase terms) {
    this.terms = terms;
  }

  /** The exact bytes that are signed: the caller checks the digest over what it receives. */
  @GetMapping("/{version}")
  ResponseEntity<byte[]> text(
      @AuthenticationPrincipal Jwt token,
      @PathVariable UUID applicationId,
      @PathVariable String version) {
    // The step token names one application; any other is as if it did not exist (PRD-001 FR-012).
    if (!applicationId.toString().equals(token.getClaimAsString("app"))) {
      throw new RefusedException(Refusal.UNKNOWN);
    }
    return ResponseEntity.ok()
        .contentType(TEXT)
        .cacheControl(CacheControl.noStore())
        .body(terms.terms(version).content());
  }
}
