package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What the routed service learns about the connection and the trace (PRD-004 FR-002). */
class ForwardingIT extends Stack {
  private static final String TRACE = "0af7651916cd43dd8448eb211c80319c";

  @Test
  @Tag("OBS-004")
  @Tag("INPUT-05")
  void headersOfTheClientAboutTheConnectionAreReplaced() {
    send(
        request("/api/v1/applications")
            .header("Forwarded", "for=203.0.113.9")
            .header("X-Forwarded-For", "203.0.113.9")
            .header("X-Forwarded-Host", "elsewhere.example")
            .header("X-Forwarded-Proto", "gopher")
            .header("X-Forwarded-Prefix", "/admin")
            .header("X-Forwarded-Port", "1")
            .header("X-Real-IP", "203.0.113.9")
            .header("traceparent", "00-" + TRACE + "-b7ad6b7169203331-01")
            .header("tracestate", "vendor=value")
            .header("baggage", "user=someone")
            .header("X-B3-TraceId", TRACE)
            .GET());

    var headers = APP.last().headers();
    assertThat(headers)
        .containsEntry("x-forwarded-for", "127.0.0.1")
        .containsEntry("x-forwarded-proto", "http")
        .containsEntry("x-forwarded-host", "127.0.0.1:" + port)
        .doesNotContainKeys(
            "forwarded",
            "x-real-ip",
            "x-forwarded-prefix",
            "x-forwarded-port",
            "tracestate",
            "baggage",
            "x-b3-traceid");
    // The gateway starts its own trace and passes it on.
    assertThat(headers.get("traceparent")).isNotNull().doesNotContain(TRACE);
    assertThat(headers.toString()).doesNotContain("203.0.113.9").doesNotContain("elsewhere");
  }
}
