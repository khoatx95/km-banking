package com.kbi.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.gateway.application.port.in.AdmitRequestUseCase;
import com.kbi.gateway.bootstrap.GatewayApplication;
import com.kbi.gateway.bootstrap.GatewayProperties;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** The context and its properties. */
class StartupIT extends Stack {
  @Autowired AdmitRequestUseCase admission;
  @Autowired GatewayProperties properties;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithItsUseCaseWired() {
    assertThat(admission).isNotNull();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.limits().requests()).isEqualTo(100_000);
    assertThat(properties.limits().requestWindow()).isEqualTo(Duration.ofMinutes(1));
    assertThat(properties.limits().passwordWindow()).isEqualTo(Duration.ofMinutes(60));
    assertThat(properties.limits().clients()).isEqualTo(100_000);
    assertThat(properties.calls().stepTimeout()).isEqualTo(Duration.ofSeconds(2));
    assertThat(properties.upstreams().app().toString()).isEqualTo(APP.url());
  }

  @Test
  @Tag("START-005")
  @Tag("CFG-002")
  @Tag("CFG-003")
  void startsNotWithMissingOrImpossibleSettings() {
    var application = new SpringApplicationBuilder(GatewayApplication.class);

    assertThatThrownBy(() ->
            application.run(
                "--server.port=0", "--management.server.port=0", "--gateway.limits.requests=0"))
        .hasStackTraceContaining("gateway");
    assertThatThrownBy(() ->
            new SpringApplicationBuilder(GatewayApplication.class)
                .run("--server.port=0", "--management.server.port=0", "--gateway.upstreams.app="))
        .hasStackTraceContaining("gateway");
  }
}
