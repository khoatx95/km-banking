package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The list where no service holds records, which is the default and the local stack: a confirmed
 * request is in effect at once.
 */
class LegalHoldNoHoldersIT {
  @Test
  @Tag("API-009")
  @Tag("CFG-004")
  void confirmedRequestsAreInEffectAndNoneWaitsForService() {
    var settings = Instances.settings("audit_no_holders", Settings.temporaryDirectory());
    settings.put("audit.hold-services", "");
    try (var instance = Instances.start(settings)) {
      var api = new Api(Instances.port(instance));
      String requested =
          api.post(
                  "/v1/legal-holds",
                  Stack.compliance("c-one"),
                  "{\"applicationId\":\""
                      + UUID.randomUUID()
                      + "\",\"change\":\"PLACE\",\"reasonCode\":\"DISPUTE\","
                      + "\"caseReference\":\"CASE-2026-8\"}")
              .json()
              .get("requestId")
              .asString();
      api.post("/v1/legal-holds/" + requested + "/confirmations", Stack.compliance("c-two"), "");

      var inEffect = api.get("/v1/legal-holds?status=IN_EFFECT", Stack.auditor());
      var applying = api.get("/v1/legal-holds?status=PENDING_SERVICES", Stack.auditor());

      assertThat(inEffect.status()).as(inEffect.body()).isEqualTo(200);
      assertThat(inEffect.json().get("items"))
          .extracting(item -> item.get("requestId").asString())
          .isEqualTo(List.of(requested));
      assertThat(applying.status()).as(applying.body()).isEqualTo(200);
      assertThat(applying.json().get("items")).isEmpty();
    }
  }
}
