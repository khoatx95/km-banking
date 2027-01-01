package com.kbi.screening.bootstrap;

import com.kbi.screening.application.port.in.RegisterPolicyUseCase;
import com.kbi.screening.domain.ScreeningPolicy;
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
  ScreeningPolicy screeningPolicy(ServiceProperties properties) {
    return read(properties.policy());
  }

  @Bean
  SmartInitializingSingleton policyRegistration(RegisterPolicyUseCase policies) {
    return policies::register;
  }

  private static ScreeningPolicy read(Resource file) {
    byte[] content;
    try (InputStream stream = file.getInputStream()) {
      content = stream.readAllBytes();
    } catch (IOException missing) {
      throw new UncheckedIOException("the screening policy cannot be read", missing);
    }
    var yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ByteArrayResource(content));
    Properties values = Objects.requireNonNull(yaml.getObject(), "policy");
    try {
      return new ScreeningPolicy(
          values.getProperty("version", ""),
          values.getProperty("approver", ""),
          Instant.parse(values.getProperty("approvedAt", "")),
          Double.parseDouble(values.getProperty("minimumScore", "0")),
          HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)));
    } catch (DateTimeParseException | NumberFormatException broken) {
      throw new IllegalStateException(
          "the screening policy names no approval time or no number", broken);
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 is not available", impossible);
    }
  }
}
