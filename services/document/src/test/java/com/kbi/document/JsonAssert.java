package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

/** Checks a published event against its contract. */
final class JsonAssert {
  private JsonAssert() {}

  static void signed(String payload, UUID command, String digest) {
    var event = Events.JSON.readTree(payload);
    assertThat(Contracts.problems("asyncapi.yaml", "TermsSigned", event)).isEmpty();
    assertThat(event.get("data").get("commandId").asString()).isEqualTo(command.toString());
    assertThat(event.get("data").get("termsDigest").asString()).isEqualTo(digest);
  }
}
