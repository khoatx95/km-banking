package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Customer steps never go out with the token of bff (PRD-004 FR-005, AC-005). */
class ProofIT extends Stack {
  private static final String APPLICATION = "/v1/applications/" + ID;

  @Test
  @Tag("AUTHN-003")
  @Tag("AUTHZ-005")
  void customerStepWithoutStepTokenReachesNobody() {
    for (HttpResponse<String> answer :
        java.util.List.of(
            send(request(APPLICATION).GET()),
            send(request(APPLICATION).header("Authorization", "Bearer ").GET()),
            send(request(APPLICATION).header("Authorization", "Basic abc").GET()),
            send(request(APPLICATION + "/terms").GET()),
            send(
                json(request(APPLICATION + "/consents"), "POST", "{}")
                    .header("Idempotency-Key", "k")))) {
      assertThat(answer.statusCode()).isEqualTo(401);
      assertThat(answer.headers().firstValue("WWW-Authenticate")).contains("Bearer");
      assertThat(answer.body()).contains("\"reason\":\"NO_STEP_TOKEN\"");
    }
    assertThat(ONBOARDING.received).isEmpty();
    assertThat(DOCUMENT.received).isEmpty();
    assertThat(KEYCLOAK.received).isEmpty();
  }

  @Test
  @Tag("AUTHZ-005")
  void stepBeforeTheStepTokenTakesNoToken() {
    var answer =
        send(json(customer("/v1/applications"), "POST", "{}").header("Idempotency-Key", "k"));

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(answer.body()).contains("\"reason\":\"TOKEN_NOT_TAKEN\"");
    assertThat(ONBOARDING.received).isEmpty();
  }

  @Test
  @Tag("AUTHZ-004")
  @Tag("AUTHN-002")
  void whatTheOwnerDeniesStaysDenied() {
    ONBOARDING.status = 404;
    assertThat(send(customer(APPLICATION).GET()).statusCode()).isEqualTo(404);
    ONBOARDING.status = 401;
    assertThat(send(customer(APPLICATION).GET()).statusCode()).isEqualTo(401);
    ONBOARDING.status = 403;
    assertThat(send(customer(APPLICATION).GET()).statusCode()).isEqualTo(403);
  }

  @Test
  @Tag("EXT-006")
  void refusalOfBffsOwnTokenIsNoFaultOfTheApp() {
    IDENTITY.status = 401;

    var answer =
        send(request(APPLICATION + "/challenges").POST(HttpRequest.BodyPublishers.noBody()));

    assertThat(answer.statusCode()).isEqualTo(503);
    assertThat(answer.body()).contains("\"reason\":\"UNAVAILABLE\"");
  }
}
