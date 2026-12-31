package com.kbi.audit.adapter.in.web;

import com.kbi.audit.application.model.HoldView;
import com.kbi.audit.application.port.in.LegalHoldUseCase;
import com.kbi.audit.domain.HoldStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.security.Principal;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Legal holds, for compliance people. */
@RestController
@RequestMapping("/v1/legal-holds")
class LegalHoldController {
  private final LegalHoldUseCase holds;

  LegalHoldController(LegalHoldUseCase holds) {
    this.holds = holds;
  }

  @PostMapping
  ResponseEntity<HoldResponse> request(@Valid @RequestBody HoldRequestBody body, Principal person) {
    HoldView view = holds.request(body.applicationId(), body.terms(), person.getName());
    return ResponseEntity.created(URI.create("/v1/legal-holds/" + view.request().id()))
        .body(HoldResponse.of(view));
  }

  @GetMapping
  HoldListResponse list(
      @RequestParam HoldStatus status,
      @RequestParam(required = false) @Nullable @Pattern(regexp = HoldListResponse.CURSOR)
          String cursor,
      @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
    return HoldListResponse.of(holds.list(status, HoldListResponse.position(cursor), limit));
  }

  @PostMapping("/{requestId}/confirmations")
  HoldResponse confirm(@PathVariable UUID requestId, Principal person) {
    return HoldResponse.of(holds.confirm(requestId, person.getName()));
  }

  @GetMapping("/{requestId}")
  HoldResponse find(@PathVariable UUID requestId) {
    return HoldResponse.of(holds.find(requestId));
  }
}
