package com.kbi.onboarding.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The onboarding orchestrator: the workflow of each application. */
@SpringBootApplication(scanBasePackages = "com.kbi.onboarding")
@ConfigurationPropertiesScan
@EnableScheduling
public class OnboardingApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(OnboardingApplication.class, args);
  }
}
