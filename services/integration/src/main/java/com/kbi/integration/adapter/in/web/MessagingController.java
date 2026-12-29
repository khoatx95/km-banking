package com.kbi.integration.adapter.in.web;

import com.kbi.integration.application.port.in.MessagingUseCase;
import com.kbi.integration.domain.Messages;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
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

/** Push messages and email. */
@RestController
@RequestMapping("/v1")
class MessagingController {
  private final MessagingUseCase messaging;

  MessagingController(MessagingUseCase messaging) {
    this.messaging = messaging;
  }

  @PostMapping("/push/messages")
  ResponseEntity<Object> push(
      @Valid @RequestBody Requests.CallBody<PushData> body, @AuthenticationPrincipal Jwt token) {
    PushData data = body.data();
    return Results.of(
        messaging.sendPush(
            body.from(token), new Messages.Push(data.deviceToken(), data.title(), data.body())));
  }

  @PostMapping("/email/messages")
  ResponseEntity<Object> email(
      @Valid @RequestBody Requests.CallBody<EmailData> body, @AuthenticationPrincipal Jwt token) {
    EmailData data = body.data();
    return Results.of(
        messaging.sendEmail(
            body.from(token), new Messages.Email(data.to(), data.subject(), data.body())));
  }

  record PushData(
      @NotNull @Pattern(regexp = "[A-Za-z0-9:_-]{1,300}") String deviceToken,
      @NotNull @Size(max = 100) @Pattern(regexp = Requests.LINE) String title,
      @NotBlank @Size(max = 500) String body) {}

  record EmailData(
      @NotNull @Email @Size(max = 254) @Pattern(regexp = Requests.LINE) String to,
      @NotNull @Size(max = 200) @Pattern(regexp = Requests.LINE) String subject,
      @NotBlank @Size(max = 5000) String body) {}
}
