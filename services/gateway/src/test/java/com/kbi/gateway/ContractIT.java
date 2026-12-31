package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What the gateway answers itself conforms to its contract. */
class ContractIT extends Stack {
  @Test
  void whatTheServerRefusesBeforeAnyFilterIsProblemDetailToo() {
    var tooLong = get("/api/v1/" + "a".repeat(20_000));

    assertThat(tooLong.statusCode()).isIn(400, 414);
    assertThat(tooLong.headers().firstValue("Content-Type").orElseThrow())
        .startsWith("application/problem+json");
    assertThat(Contracts.problems("Problem", tooLong.body())).isEmpty();
    assertThat(tooLong.body()).doesNotContain("Tomcat").doesNotContain("<html");
    assertThat(APP.received).isEmpty();
  }

  @Test
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-004")
  @Tag("CONTRACT-007")
  @Tag("API-002")
  @Tag("API-007")
  @Tag("ERR-002")
  @Tag("CONFIG-05")
  void everyRefusalIsProblemDetail() {
    APP.status = 0;
    List<HttpResponse<String>> refusals =
        List.of(
            get("/elsewhere"),
            get("/api/v1/a;b"),
            send(
                request("/api/v1/a")
                    .PUT(
                        HttpRequest.BodyPublishers.ofInputStream(
                            () -> new java.io.ByteArrayInputStream(new byte[1])))),
            get("/api/v1/a"));

    assertThat(refusals).extracting(HttpResponse::statusCode).containsExactly(404, 400, 411, 503);
    for (var refusal : refusals) {
      assertThat(refusal.headers().firstValue("Content-Type").orElseThrow())
          .startsWith("application/problem+json");
      assertThat(Contracts.problems("Problem", refusal.body())).isEmpty();
      var problem = Contracts.JSON.readTree(refusal.body());
      assertThat(problem.get("status").asInt()).isEqualTo(refusal.statusCode());
      assertThat(problem.get("title").asString()).isNotBlank();
      assertThat(refusal.body()).doesNotContain("Exception").doesNotContain("at com.");
    }
  }
}
