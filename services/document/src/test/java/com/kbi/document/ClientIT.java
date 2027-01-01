package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.document.application.model.Delivery;
import com.kbi.document.application.port.in.SigningUseCase;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;

/** The calls to the application and integration services, and what happens when they fail. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClientIT extends Stack {
  private static final String SIGNINGS = "e-signature/signings";

  @Autowired SigningUseCase signings;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void ask(UUID application) {
    signings.requested(
        new Delivery(UUID.randomUUID(), application, nextSequence()),
        UUID.randomUUID(),
        TERMS,
        TERMS_DIGEST);
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsCarryTheTokenAndTheBodiesOfTheContracts() {
    UUID application = applicant();
    stored(application, "SELFIE", jpeg());

    ask(application);

    var consents = others().received("/" + application + "/consents").getFirst();
    assertThat(consents.method()).isEqualTo("GET");
    assertThat(consents.headers().get("authorization")).isEqualTo("Bearer service-token");
    var signing = others().received(SIGNINGS).getLast();
    assertThat(signing.method()).isEqualTo("POST");
    assertThat(signing.headers().get("content-type")).isEqualTo("application/json");
    String integration = "../../integration/api/openapi.yaml";
    assertThat(
            Contracts.problems(
                integration, "StartSigningRequest", Events.JSON.readTree(signing.body())))
        .isEmpty();
    assertThat(others().received("/token"))
        .allMatch(call -> call.body().contains("grant_type=client_credentials"))
        .anyMatch(call -> call.body().contains("scope=aud-integration"))
        .anyMatch(call -> call.body().contains("scope=aud-application"));
  }

  @Test
  @Tag("EXT-006")
  void theStubsAnswerAsTheContractsOfTheOtherServicesSay() {
    String application = "../../application/api/openapi.yaml";
    String integration = "../../integration/api/openapi.yaml";

    assertThat(
            Contracts.problems(
                application, "DataVersion", Events.JSON.readTree(Others.applicant("NGUYEN VAN A"))))
        .isEmpty();
    assertThat(
            Contracts.problems(
                application,
                "ConsentPage",
                Events.JSON.readTree(
                    Others.consentPage(java.util.List.of("IDENTITY_DOCUMENT", "BIOMETRIC")))))
        .isEmpty();
    assertThat(
            Contracts.problems(
                integration,
                "StartSigningResult",
                Events.JSON.readTree(
                    others().operation(UUID.randomUUID(), ", \"providerReference\": \"s-1\""))))
        .isEmpty();
    assertThat(
            Contracts.problems(
                integration,
                "GetEvidenceResult",
                Events.JSON.readTree(
                    others()
                        .operation(
                            UUID.randomUUID(),
                            ", \"result\": {\"signature\": \"x\", \"certificateChain\": [],"
                                + " \"signedAt\": \"2026-12-01T00:00:00Z\"}"))))
        .isEmpty();
  }

  @Test
  @Tag("EXT-008")
  void unreadableAnswerStartsNoSigningAndStoresNoFile() {
    UUID application = applicant();
    others().outcome = "PERHAPS";
    ask(application);
    others().reset();
    others().data.put(application.toString(), "{\"values\": 1}");
    ask(application);
    others().consents.remove(application.toString());

    assertThat(rows("signing", application)).isZero();
    assertThat(upload(application, UUID.randomUUID(), "SELFIE", jpeg()).status()).isEqualTo(403);
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  @Tag("RESOURCE-003")
  void slowServiceEndsAtTheTimeLimit() {
    UUID application = applicant();
    others().delayed.put(SIGNINGS, 15_000L);
    Instant asked = Instant.now();

    ask(application);

    assertThat(Duration.between(asked, Instant.now()))
        .isBetween(Duration.ofSeconds(12), Duration.ofSeconds(14));
    assertThat(rows("signing", application)).isZero();
    others().reset();
    ask(application);
    assertThat(rows("signing", application)).isEqualTo(1);
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerStopsCallingFailingServiceAndTriesItAgainLater() {
    UUID application = applicant();
    others().failing.put("/consents", 500);
    for (int call = 0; call < 10; call++) {
      assertThat(upload(application, UUID.randomUUID(), "SELFIE", jpeg()).status()).isEqualTo(503);
    }
    int calls = others().received("/" + application + "/consents").size();

    var refused = upload(application, UUID.randomUUID(), "SELFIE", jpeg());

    assertThat(refused.status()).isEqualTo(503);
    assertThat(refused.header("Retry-After")).isEqualTo("5");
    assertThat(others().received("/" + application + "/consents")).hasSize(calls);
    others().reset();
    await()
        .atMost(Duration.ofSeconds(30))
        .pollInterval(Duration.ofSeconds(1))
        .untilAsserted(() ->
            assertThat(upload(application, UUID.randomUUID(), "SELFIE", jpeg()).status())
                .isEqualTo(200));
  }
}
