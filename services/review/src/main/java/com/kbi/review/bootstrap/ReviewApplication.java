package com.kbi.review.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Queues the applications sent to people and reports what two reviewers decided. */
@SpringBootApplication(scanBasePackages = "com.kbi.review")
@ConfigurationPropertiesScan
@EnableScheduling
public class ReviewApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(ReviewApplication.class, args);
  }
}
