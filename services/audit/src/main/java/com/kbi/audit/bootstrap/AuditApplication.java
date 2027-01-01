package com.kbi.audit.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The audit service. */
@SpringBootApplication(scanBasePackages = "com.kbi.audit")
@ConfigurationPropertiesScan
@EnableScheduling
public class AuditApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(AuditApplication.class, args);
  }
}
