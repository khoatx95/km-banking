package com.kbi.bff.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** One API for the app: every step is relayed to the service that owns it. */
@SpringBootApplication(scanBasePackages = "com.kbi.bff")
@ConfigurationPropertiesScan
public class BffApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(BffApplication.class, args);
  }
}
