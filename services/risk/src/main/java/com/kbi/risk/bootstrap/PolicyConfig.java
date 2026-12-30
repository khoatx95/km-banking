package com.kbi.risk.bootstrap;

import com.kbi.risk.application.port.in.RegisterPolicyUseCase;
import com.kbi.risk.domain.RiskPolicy;
import com.kbi.risk.domain.Rules;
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
  RiskPolicy riskPolicy(ServiceProperties properties) {
    return read(properties.policy());
  }

  @Bean
  SmartInitializingSingleton policyRegistration(RegisterPolicyUseCase policies) {
    return policies::register;
  }

  private static RiskPolicy read(Resource file) {
    byte[] content;
    try (InputStream stream = file.getInputStream()) {
      content = stream.readAllBytes();
    } catch (IOException missing) {
      throw new UncheckedIOException("the risk policy cannot be read", missing);
    }
    var yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ByteArrayResource(content));
    Properties values = Objects.requireNonNull(yaml.getObject(), "policy");
    try {
      return new RiskPolicy(
          values.getProperty("version", ""),
          values.getProperty("approver", ""),
          Instant.parse(values.getProperty("approvedAt", "")),
          new Rules(
              score(values, "faceComfort"),
              score(values, "attackComfort"),
              score(values, "textComfort"),
              points(values, "facePoints"),
              points(values, "attackPoints"),
              points(values, "textPoints"),
              points(values, "reviewScore"),
              points(values, "rejectScore")),
          HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)));
    } catch (DateTimeParseException | NumberFormatException broken) {
      throw new IllegalStateException(
          "the risk policy names no approval time or no number", broken);
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 is not available", impossible);
    }
  }

  // A missing value is not a number, so it stops the start.
  private static double score(Properties values, String name) {
    return Double.parseDouble(values.getProperty("rules." + name, ""));
  }

  private static int points(Properties values, String name) {
    return Integer.parseInt(values.getProperty("rules." + name, ""));
  }
}
