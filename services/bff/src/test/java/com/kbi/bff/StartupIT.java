package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.bff.application.port.in.RelayStepUseCase;
import com.kbi.bff.bootstrap.BffApplication;
import com.kbi.bff.bootstrap.BffProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** The context, its properties and the approval of the texts. */
class StartupIT extends Stack {
  @Autowired RelayStepUseCase relay;
  @Autowired BffProperties properties;

  @Test
  @Tag("START-001")
  @Tag("START-002")
  @Tag("START-003")
  void theContextStartsWithItsUseCasesWired() {
    assertThat(relay).isNotNull();
  }

  @Test
  @Tag("CFG-001")
  @Tag("CFG-004")
  void propertiesBindAndTheEnvironmentOfTheTestOverridesTheDefaults() {
    assertThat(properties.calls().stepTimeout()).isEqualTo(Duration.ofSeconds(2));
    assertThat(properties.calls().fileBytes()).isEqualTo(10_551_296);
    assertThat(properties.features().journeyEnabled()).isTrue();
    assertThat(properties.services().onboarding().toString()).isEqualTo(ONBOARDING.url());
    assertThat(properties.services().toString()).doesNotContain("test-only-secret");
  }

  @Test
  @Tag("START-005")
  @Tag("CFG-002")
  @Tag("CFG-003")
  void startsNotWithoutItsSecretOrWithImpossibleSettings() {
    assertThatThrownBy(() -> start("--bff.services.client-secret=")).hasStackTraceContaining("bff");
    assertThatThrownBy(() -> start("--bff.services.client-secret=x", "--bff.calls.json-bytes=0"))
        .hasStackTraceContaining("bff");
  }

  @Test
  @Tag("CFG-002")
  @Tag("START-005")
  void startsNotWithUnapprovedConsentText(@TempDir Path directory) throws IOException {
    Path list = directory.resolve("consent.yaml");
    Files.writeString(directory.resolve("text.txt"), "words");
    Files.writeString(
        list,
        """
        texts:
          - purpose: DATA_PROCESSING
            version: v1
            file: text.txt
            approvedAt: "2026-01-01T00:00:00Z"
        """);

    assertThatThrownBy(
            () -> start("--bff.services.client-secret=x", "--bff.consent-texts=file:" + list))
        .hasStackTraceContaining("a consent text needs");
  }

  private static void start(String... settings) {
    var arguments = new java.util.ArrayList<>(java.util.List.of("--server.port=0"));
    arguments.addAll(java.util.List.of(settings));
    new SpringApplicationBuilder(BffApplication.class).run(arguments.toArray(String[]::new));
  }
}
