package com.kbi.bff;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlMapFactoryBean;
import org.springframework.core.io.FileSystemResource;

/**
 * The app gets what the owner's contract says: every schema that bff takes over from an owner is
 * the owner's own. A change of an owner that bff's contract does not follow fails here.
 */
class CompatibilityIT {
  private static final Map<String, String> OWNERS =
      Map.ofEntries(
          Map.entry("Application", "onboarding"),
          Map.entry("Code", "onboarding"),
          Map.entry("CodeSent", "onboarding"),
          Map.entry("Consent", "onboarding"),
          Map.entry("CustomerData", "onboarding"),
          Map.entry("PhoneNumber", "onboarding"),
          Map.entry("Start", "onboarding"),
          Map.entry("Terms", "onboarding"),
          Map.entry("WebAuthnObject", "onboarding"),
          Map.entry("Challenge", "identity"),
          Map.entry("Signature", "identity"),
          Map.entry("StepToken", "identity"),
          Map.entry("Authentication", "identity"),
          Map.entry("AuthenticationOutcome", "identity"),
          Map.entry("CreationOptions", "identity"),
          Map.entry("Credential", "identity"),
          Map.entry("OldDeviceChallenge", "identity"),
          Map.entry("Recovery", "identity"),
          Map.entry("RecoveryConsentText", "identity"),
          Map.entry("RecoveryProof", "identity"),
          Map.entry("RecoveryPurpose", "identity"),
          Map.entry("RecoveryStart", "identity"),
          Map.entry("Suspension", "identity"),
          Map.entry("File", "document"),
          Map.entry("PushTarget", "notification"));

  private static Map<?, ?> schemas(String service) {
    var yaml = new YamlMapFactoryBean();
    yaml.setResources(new FileSystemResource("../" + service + "/api/openapi.yaml"));
    return (Map<?, ?>) ((Map<?, ?>) yaml.getObject().get("components")).get("schemas");
  }

  @Test
  @Tag("CONTRACT-006")
  void theSchemasOfTheOwnersAreTheSame() {
    Map<?, ?> own = schemas("bff");

    OWNERS.forEach((name, owner) ->
        assertThat(own.get(name)).as("%s of %s", name, owner).isEqualTo(schemas(owner).get(name)));
    assertThat(own.keySet().stream().map(String::valueOf))
        .containsExactlyInAnyOrderElementsOf(
            java.util.stream.Stream.concat(
                    OWNERS.keySet().stream(),
                    java.util.stream.Stream.of(
                        "ConsentTexts", "Problem", "RecoveryText", "TermsText"))
                .toList());
  }
}
