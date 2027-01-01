package com.kbi.gateway.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** The only entry from outside: two routes, limits per address and the forwarding headers. */
@SpringBootApplication(scanBasePackages = "com.kbi.gateway")
@ConfigurationPropertiesScan
public class GatewayApplication {
  /**
   * Starts the service.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    SpringApplication.run(GatewayApplication.class, args);
  }
}
