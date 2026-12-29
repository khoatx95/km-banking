package com.kbi.document.adapter.in.web;

import com.kbi.document.application.model.Download;
import com.kbi.document.application.model.GrantRequest;
import com.kbi.document.application.model.IssuedGrant;
import com.kbi.document.application.port.in.GrantUseCase;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The grants and the content that they give once (PRD-001 FR-021). */
@RestController
@RequestMapping("/v1/read-grants")
class GrantController {
  private final GrantUseCase grants;

  GrantController(GrantUseCase grants) {
    this.grants = grants;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  IssuedGrant issue(@AuthenticationPrincipal Jwt token, @Valid @RequestBody GrantBody body) {
    return grants.issue(
        client(token),
        new GrantRequest(body.applicationId(), body.fileId(), body.reader(), body.purpose()));
  }

  @GetMapping("/{grant}/content")
  ResponseEntity<byte[]> content(@AuthenticationPrincipal Jwt token, @PathVariable String grant) {
    Download download = grants.read(client(token), grant);
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_TYPE, download.mediaType().value())
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment")
        .cacheControl(CacheControl.noStore())
        .body(download.content());
  }

  private static String client(Jwt token) {
    return Objects.requireNonNull(token.getClaimAsString("azp"), "azp");
  }
}
