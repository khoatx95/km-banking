package com.kbi.onboarding.adapter.in.web;

import com.kbi.onboarding.application.model.StepRequest;
import com.kbi.onboarding.application.port.in.CustomerStepUseCase;
import com.kbi.onboarding.application.port.in.PasskeyUseCase;
import com.kbi.onboarding.application.port.in.TermsUseCase;
import com.kbi.onboarding.domain.Terms;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The steps of the customer, with the step token of the application (PRD-001 FR-012). */
@RestController
@RequestMapping("/v1/applications/{applicationId}")
class CustomerController {
  private static final String KEY_HEADER = "Idempotency-Key";

  private final CustomerStepUseCase steps;
  private final PasskeyUseCase passkeys;
  private final JsonMapper json;

  private final TermsUseCase terms;

  CustomerController(
      CustomerStepUseCase steps, PasskeyUseCase passkeys, TermsUseCase terms, JsonMapper json) {
    this.terms = terms;
    this.steps = steps;
    this.passkeys = passkeys;
    this.json = json;
  }

  @GetMapping
  ApplicationResponse status(@PathVariable UUID applicationId, @AuthenticationPrincipal Jwt token) {
    Requests.owned(token, applicationId);
    return ApplicationResponse.of(steps.status(applicationId));
  }

  @PostMapping("/consents")
  ApplicationResponse consent(
      @PathVariable UUID applicationId,
      @RequestHeader(KEY_HEADER) @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @Valid @RequestBody ConsentBody body,
      @AuthenticationPrincipal Jwt token) {
    Requests.owned(token, applicationId);
    var request =
        new StepRequest(applicationId, idempotencyKey, body.purpose() + " " + body.textVersion());
    return ApplicationResponse.of(steps.consent(request, body.purpose(), body.textVersion()));
  }

  @PostMapping("/data")
  ApplicationResponse data(
      @PathVariable UUID applicationId,
      @RequestHeader(KEY_HEADER) @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @Valid @RequestBody CustomerDataBody body,
      @AuthenticationPrincipal Jwt token) {
    Requests.owned(token, applicationId);
    var request =
        new StepRequest(
            applicationId, idempotencyKey, json.writeValueAsString(new TreeMap<>(body.values())));
    return ApplicationResponse.of(steps.enterData(request, body.values()));
  }

  @PostMapping("/passkey-options")
  ObjectNode passkeyOptions(@PathVariable UUID applicationId, @AuthenticationPrincipal Jwt token) {
    Requests.owned(token, applicationId);
    return (ObjectNode) json.readTree(passkeys.options(applicationId));
  }

  @PostMapping("/passkeys")
  ApplicationResponse passkey(
      @PathVariable UUID applicationId,
      @RequestHeader(KEY_HEADER) @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @RequestBody ObjectNode credential,
      @AuthenticationPrincipal Jwt token) {
    Requests.owned(token, applicationId);
    String content = json.writeValueAsString(credential);
    var request = new StepRequest(applicationId, idempotencyKey, content);
    return ApplicationResponse.of(passkeys.register(request, content));
  }

  @PostMapping("/submissions")
  ApplicationResponse submit(
      @PathVariable UUID applicationId,
      @RequestHeader(KEY_HEADER) @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @AuthenticationPrincipal Jwt token) {
    Requests.owned(token, applicationId);
    return ApplicationResponse.of(
        steps.submit(new StepRequest(applicationId, idempotencyKey, "submit")));
  }

  @GetMapping("/terms")
  TermsResponse terms(@PathVariable UUID applicationId, @AuthenticationPrincipal Jwt token) {
    Requests.owned(token, applicationId);
    return TermsResponse.of(terms.toAccept(applicationId));
  }

  @PostMapping("/terms-acceptances")
  ApplicationResponse acceptTerms(
      @PathVariable UUID applicationId,
      @RequestHeader(KEY_HEADER) @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @Valid @RequestBody TermsAcceptanceBody body,
      @AuthenticationPrincipal Jwt token) {
    Requests.owned(token, applicationId);
    var request =
        new StepRequest(applicationId, idempotencyKey, body.version() + " " + body.digest());
    return ApplicationResponse.of(terms.accept(request, new Terms(body.version(), body.digest())));
  }

  @PostMapping("/cancellations")
  ApplicationResponse cancel(
      @PathVariable UUID applicationId,
      @RequestHeader(KEY_HEADER) @Pattern(regexp = Requests.KEY) String idempotencyKey,
      @AuthenticationPrincipal Jwt token) {
    Requests.owned(token, applicationId);
    return ApplicationResponse.of(
        steps.cancel(new StepRequest(applicationId, idempotencyKey, "cancel")));
  }
}
