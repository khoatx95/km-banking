package com.kbi.risk.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Decides about each application from the results of the checks. */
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
