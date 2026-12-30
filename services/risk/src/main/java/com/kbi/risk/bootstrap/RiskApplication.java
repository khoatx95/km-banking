package com.kbi.risk.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Checks the ID card, face and liveness of applicants. */
@SpringBootApplication(scanBasePackages = "com.kbi.risk")
@ConfigurationPropertiesScan
@EnableScheduling
public class RiskApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(RiskApplication.class, args);
  }
}
