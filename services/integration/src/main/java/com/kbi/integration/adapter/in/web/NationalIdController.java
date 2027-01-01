package com.kbi.integration.adapter.in.web;

import com.kbi.integration.application.port.in.NationalIdUseCase;
import com.kbi.integration.domain.Identities;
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

/** Operations of the national ID system. */
@RestController
@RequestMapping("/v1/national-id")
class NationalIdController {
  private final NationalIdUseCase nationalId;

  NationalIdController(NationalIdUseCase nationalId) {
    this.nationalId = nationalId;
  }

  @PostMapping("/chip-verifications")
  ResponseEntity<Object> verifyChip(
      @Valid @RequestBody Requests.CallBody<Chip> body, @AuthenticationPrincipal Jwt token) {
    Chip data = body.data();
    return Results.of(
        nationalId.verifyChip(
            body.from(token), new Identities.Chip(data.documentNumber(), data.securityObject())));
  }

  @PostMapping("/identity-data")
  ResponseEntity<Object> readIdentity(
      @Valid @RequestBody Requests.CallBody<Person> body, @AuthenticationPrincipal Jwt token) {
    Person data = body.data();
    return Results.of(
        nationalId.readIdentity(
            body.from(token),
            new Identities.IdentityRequest(data.identityNumber(), data.consentReference())));
  }

  record Chip(
      @NotNull @Pattern(regexp = "[0-9]{9,12}") String documentNumber,
      @NotNull @Size(max = 8000) @Pattern(regexp = "[A-Za-z0-9+/=]+") String securityObject) {}

  record Person(
      @NotNull @Pattern(regexp = "[0-9]{12}") String identityNumber,
      @NotNull @Pattern(regexp = Requests.KEY) String consentReference) {}
}
