package com.kbi.review.adapter.in.web;

import com.kbi.review.application.model.Content;
import com.kbi.review.application.model.Identity;
import com.kbi.review.application.port.in.OpeningUseCase;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Opening a masked value or image. Each request is audited, so it is a POST and never cached. */
@RestController
class OpeningController {
  private final OpeningUseCase openings;

  OpeningController(OpeningUseCase openings) {
    this.openings = openings;
  }

  @PostMapping("/v1/cases/{caseId}/identity-openings")
  ResponseEntity<Identity> identity(@PathVariable UUID caseId, Principal reviewer) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(openings.identity(caseId, reviewer.getName()));
  }

  @PostMapping("/v1/cases/{caseId}/files/{fileId}/openings")
  ResponseEntity<byte[]> file(
      @PathVariable UUID caseId, @PathVariable UUID fileId, Principal reviewer) {
    Content content = openings.file(caseId, reviewer.getName(), fileId);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        // The console shows the file itself; a browser must not guess another type.
        .header("X-Content-Type-Options", "nosniff")
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment")
        .header(HttpHeaders.CONTENT_TYPE, content.contentType())
        .body(content.bytes());
  }
}
