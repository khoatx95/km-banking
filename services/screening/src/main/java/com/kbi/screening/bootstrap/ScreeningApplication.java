package com.kbi.screening.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Screens applicants against watchlists, the blocklist and the existing customers. */
@SpringBootApplication(scanBasePackages = "com.kbi.screening")
@ConfigurationPropertiesScan
@EnableScheduling
public class ScreeningApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(ScreeningApplication.class, args);
  }
}
