package com.kbi.application.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The application service: customer data and consent. */
@SpringBootApplication(scanBasePackages = "com.kbi.application")
@ConfigurationPropertiesScan
@EnableScheduling
public class CustomerApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(CustomerApplication.class, args);
  }
}
