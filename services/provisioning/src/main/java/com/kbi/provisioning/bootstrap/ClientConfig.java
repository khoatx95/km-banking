package com.kbi.provisioning.bootstrap;

import com.kbi.provisioning.adapter.out.client.ApplicationClient;
import com.kbi.provisioning.adapter.out.client.CoreBankClient;
import com.kbi.provisioning.adapter.out.client.ServiceClient;
import com.kbi.provisioning.adapter.out.client.ServiceTokens;
import com.kbi.provisioning.application.port.out.Applicants;
import com.kbi.provisioning.application.port.out.CoreBank;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Connects the services that provisioning calls. */
@Configuration(proxyBeanMethods = false)
class ClientConfig {
  private static final Duration READ_LIMIT = Duration.ofSeconds(5);

  /** Longer than the total limit integration has for a creation (SAD-002). */
  private static final Duration BANK_LIMIT = Duration.ofSeconds(20);

  @Bean
  Applicants applicants(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new ApplicationClient(
        client("application", services.application(), READ_LIMIT, services, bundles, json, clock),
        json);
  }

  @Bean
  CoreBank coreBank(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new CoreBankClient(
        client("integration", services.integration(), BANK_LIMIT, services, bundles, json, clock),
        json,
        properties.product());
  }

  private static ServiceClient client(
      String audience,
      URI base,
      Duration limit,
      ServiceProperties.Services services,
      SslBundles bundles,
      JsonMapper json,
      Clock clock) {
    var builder =
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(2));
    String bundle = services.sslBundle();
    if (bundle != null) {
      builder.sslContext(bundles.getBundle(bundle).createSslContext());
    }
    HttpClient http = builder.build();
    var grant =
        new ServiceTokens.Grant(
            services.tokenUri(), services.clientId(), services.clientSecret(), audience);
    var tokens = new ServiceTokens(grant, http, json, clock);
    // After half of the last 20 calls failed, calls are refused for 10 seconds (DEC-033).
    var breaker =
        CircuitBreaker.of(
            audience,
            CircuitBreakerConfig.custom()
                .slidingWindowSize(20)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .build());
    return new ServiceClient(http, base, tokens, breaker, limit);
  }
}
