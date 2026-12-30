package com.kbi.provisioning.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Opens and closes customer records and accounts in core banking. */
@SpringBootApplication(scanBasePackages = "com.kbi.provisioning")
@ConfigurationPropertiesScan
@EnableScheduling
public class ProvisioningApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(ProvisioningApplication.class, args);
  }
}
