package com.kbi.identity.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Proves phone numbers, binds devices, registers passkeys and issues step tokens. */
@SpringBootApplication(scanBasePackages = "com.kbi.identity")
@ConfigurationPropertiesScan
@EnableScheduling
public class IdentityApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(IdentityApplication.class, args);
  }
}
