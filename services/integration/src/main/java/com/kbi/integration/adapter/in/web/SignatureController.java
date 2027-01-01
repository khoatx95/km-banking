package com.kbi.integration.adapter.in.web;

import com.kbi.integration.application.port.in.SignatureUseCase;
import com.kbi.integration.domain.Signatures;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Electronic signing of a digest. */
@RestController
@RequestMapping("/v1/e-signature")
class SignatureController {
  private final SignatureUseCase signatures;

  SignatureController(SignatureUseCase signatures) {
    this.signatures = signatures;
  }

  @PostMapping("/signings")
  ResponseEntity<Object> startSigning(
      @Valid @RequestBody Requests.CallBody<Signing> body, @AuthenticationPrincipal Jwt token) {
    Signing data = body.data();
    return Results.of(
        signatures.startSigning(
            body.from(token), new Signatures.Request(data.digest(), data.signerName())));
  }

  @PostMapping("/evidence-requests")
  ResponseEntity<Object> evidence(
      @Valid @RequestBody Requests.CallBody<Wanted> body, @AuthenticationPrincipal Jwt token) {
    Wanted data = body.data();
    return Results.of(
        signatures.evidence(
            body.from(token), new Signatures.EvidenceRequest(data.signingReference())));
  }

  record Signing(
      @NotNull @Pattern(regexp = "[0-9a-f]{64}") String digest,
      @NotNull @Size(max = 200) @Pattern(regexp = Requests.LINE) String signerName) {}

  record Wanted(@NotNull @Pattern(regexp = Requests.KEY) String signingReference) {}
}
