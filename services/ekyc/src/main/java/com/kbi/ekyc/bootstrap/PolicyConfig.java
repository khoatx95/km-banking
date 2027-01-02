package com.kbi.ekyc.bootstrap;

import com.kbi.ekyc.application.port.in.RegisterPolicyUseCase;
import com.kbi.ekyc.domain.EkycPolicy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Properties;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

/** Reads the approved policy and registers it before any command is read. */
@Configuration(proxyBeanMethods = false)
class PolicyConfig {
  @Bean
  EkycPolicy ekycPolicy(ServiceProperties properties) {
    return read(properties.policy());
  }

  @Bean
  SmartInitializingSingleton policyRegistration(RegisterPolicyUseCase policies) {
    return policies::register;
  }

  private static EkycPolicy read(Resource file) {
    byte[] content;
    try (InputStream stream = file.getInputStream()) {
      content = stream.readAllBytes();
    } catch (IOException missing) {
      throw new UncheckedIOException("the eKYC policy cannot be read", missing);
    }
    var yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ByteArrayResource(content));
    Properties values = Objects.requireNonNull(yaml.getObject(), "policy");
    try {
      return new EkycPolicy(
          values.getProperty("version", ""),
          values.getProperty("approver", ""),
          Instant.parse(values.getProperty("approvedAt", "")),
          new EkycPolicy.Thresholds(
              score(values, "facePass"),
              score(values, "faceReview"),
              score(values, "attackReview"),
              score(values, "attackReject"),
              score(values, "textConfidence")),
          new EkycPolicy.RecoveryThresholds(
              likeness(values, "chipFace"), likeness(values, "onboardingFace")),
          HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)));
    } catch (DateTimeParseException | NumberFormatException broken) {
      throw new IllegalStateException(
          "the eKYC policy names no approval time or no number", broken);
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 is not available", impossible);
    }
  }

  private static EkycPolicy.Likeness likeness(Properties values, String name) {
    return new EkycPolicy.Likeness(
        number(values, "recovery." + name + "Pass"), number(values, "recovery." + name + "Review"));
  }

  private static double score(Properties values, String name) {
    return number(values, "thresholds." + name);
  }

  private static double number(Properties values, String name) {
    // A missing threshold is not a number, so it stops the start.
    return Double.parseDouble(values.getProperty(name, ""));
  }
}
