package com.kbi.gateway.bootstrap;

import com.kbi.gateway.adapter.out.memory.InMemoryClientCounters;
import com.kbi.gateway.application.port.out.ClientCounters;
import com.kbi.gateway.application.service.AdmissionService;
import com.kbi.gateway.domain.ClientWindows;
import com.kbi.gateway.domain.Limit;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The use case and its counters. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  ClientCounters clientCounters(GatewayProperties properties) {
    var limits = properties.limits();
    var requests = new Limit(limits.requests(), limits.requestWindow());
    var passwords = new Limit(limits.passwords(), limits.passwordWindow());
    return new InMemoryClientCounters(
        () -> new ClientWindows(requests, passwords), limits.clients(), limits.idle());
  }

  @Bean
  AdmissionService admission(ClientCounters counters, Clock clock) {
    return new AdmissionService(counters, clock);
  }
}
