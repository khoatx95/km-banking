package com.kbi.notification.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Sends push, SMS and email messages about applications. */
@SpringBootApplication(scanBasePackages = "com.kbi.notification")
@ConfigurationPropertiesScan
@EnableScheduling
public class NotificationApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(NotificationApplication.class, args);
  }
}
