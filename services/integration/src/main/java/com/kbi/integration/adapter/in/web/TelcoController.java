package com.kbi.integration.adapter.in.web;

import com.kbi.integration.application.port.in.TelcoUseCase;
import com.kbi.integration.domain.Messages;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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

/** Operations of the telco. */
@RestController
@RequestMapping("/v1/telco")
class TelcoController {
  private final TelcoUseCase telco;

  TelcoController(TelcoUseCase telco) {
    this.telco = telco;
  }

  @PostMapping("/sim-owner-checks")
  ResponseEntity<Object> checkSimOwner(
      @Valid @RequestBody Requests.CallBody<Subscriber> body, @AuthenticationPrincipal Jwt token) {
    Subscriber data = body.data();
    return Results.of(
        telco.checkSimOwner(
            body.from(token),
            new Messages.Subscriber(data.phoneNumber(), data.identityNumber(), data.fullName())));
  }

  @PostMapping("/sms")
  ResponseEntity<Object> sendSms(
      @Valid @RequestBody Requests.CallBody<Text> body, @AuthenticationPrincipal Jwt token) {
    Text data = body.data();
    return Results.of(
        telco.sendSms(body.from(token), new Messages.Sms(data.phoneNumber(), data.text())));
  }

  record Subscriber(
      @NotNull @Pattern(regexp = "\\+[1-9][0-9]{7,14}") String phoneNumber,
      @NotNull @Pattern(regexp = "[0-9]{12}") String identityNumber,
      @NotNull @Size(max = 200) @Pattern(regexp = Requests.LINE) String fullName) {}

  record Text(
      @NotNull @Pattern(regexp = "\\+[1-9][0-9]{7,14}") String phoneNumber,
      @NotBlank @Size(max = 600) String text) {}
}
