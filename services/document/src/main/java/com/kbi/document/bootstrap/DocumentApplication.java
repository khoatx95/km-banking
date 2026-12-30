package com.kbi.document.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Keeps the files of applications, grants one-time reads and signs the terms. */
@SpringBootApplication(scanBasePackages = "com.kbi.document")
@ConfigurationPropertiesScan
@EnableScheduling
public class DocumentApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(DocumentApplication.class, args);
  }
}
