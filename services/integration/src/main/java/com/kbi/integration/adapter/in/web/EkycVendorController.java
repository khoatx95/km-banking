package com.kbi.integration.adapter.in.web;

import com.kbi.integration.application.port.in.EkycVendorUseCase;
import com.kbi.integration.domain.Faces;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Operations of the eKYC vendor, on images named by read grants. */
@RestController
@RequestMapping("/v1/ekyc-vendor")
class EkycVendorController {
  private final EkycVendorUseCase vendor;

  EkycVendorController(EkycVendorUseCase vendor) {
    this.vendor = vendor;
  }

  @PostMapping("/text-extractions")
  ResponseEntity<Object> extractText(
      @Valid @RequestBody Requests.CallBody<Card> body, @AuthenticationPrincipal Jwt token) {
    Card data = body.data();
    return Results.of(
        vendor.extractText(body.from(token), image(data.front()), image(data.back())));
  }

  @PostMapping("/face-matches")
  ResponseEntity<Object> matchFaces(
      @Valid @RequestBody Requests.CallBody<Comparison> body, @AuthenticationPrincipal Jwt token) {
    Comparison data = body.data();
    return Results.of(
        vendor.matchFaces(body.from(token), image(data.portrait()), image(data.selfie())));
  }

  @PostMapping("/attack-detections")
  ResponseEntity<Object> detectAttack(
      @Valid @RequestBody Requests.CallBody<Selfie> body, @AuthenticationPrincipal Jwt token) {
    Selfie data = body.data();
    return Results.of(vendor.detectAttack(body.from(token), image(data.selfie())));
  }

  private static Faces.Image image(Grants grants) {
    return new Faces.Image(grants.grants());
  }

  /** A grant is one path segment of the document service: it never starts with a dot. */
  private static final String GRANT = "[A-Za-z0-9_~-][A-Za-z0-9._~-]{0,199}";

  /** One single-use read grant for each attempt. */
  record Grants(
      @NotNull @Size(min = 1, max = 3) List<@NotNull @Pattern(regexp = GRANT) String> grants) {}

  record Card(@NotNull @Valid Grants front, @NotNull @Valid Grants back) {}

  record Comparison(@NotNull @Valid Grants portrait, @NotNull @Valid Grants selfie) {}

  record Selfie(@NotNull @Valid Grants selfie) {}
}
