package com.kbi.integration.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The integration service: every outside system behind an adapter. */
@SpringBootApplication(scanBasePackages = "com.kbi.integration")
@ConfigurationPropertiesScan
@EnableScheduling
public class IntegrationApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(IntegrationApplication.class, args);
  }
}
