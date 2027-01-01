package com.kbi.console.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The console of staff. */
// Staff sign in at Keycloak: the service holds no password, not even a generated one.
@SpringBootApplication(
    scanBasePackages = "com.kbi.console",
    exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
@EnableScheduling
public class ConsoleApplication {
  /** Starts the service. */
  public static void main(String[] args) {
    SpringApplication.run(ConsoleApplication.class, args);
  }
}
