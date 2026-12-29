package com.kbi.ekyc.bootstrap;

import com.kbi.ekyc.adapter.out.client.ApplicationClient;
import com.kbi.ekyc.adapter.out.client.DocumentClient;
import com.kbi.ekyc.adapter.out.client.IntegrationClient;
import com.kbi.ekyc.adapter.out.client.ServiceClient;
import com.kbi.ekyc.adapter.out.client.ServiceTokens;
import com.kbi.ekyc.application.port.out.Captures;
import com.kbi.ekyc.application.port.out.CustomerData;
import com.kbi.ekyc.application.port.out.Verification;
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

/** Connects the services that ekyc calls. */
@Configuration(proxyBeanMethods = false)
class ClientConfig {
  private static final Duration APPLICATION_LIMIT = Duration.ofSeconds(5);
  private static final Duration DOCUMENT_LIMIT = Duration.ofSeconds(5);
  // integration retries the national identity system for up to 12 s and the vendor for up to
  // 22 s (PRD-002 providers).
  private static final Duration NATIONAL_ID_LIMIT = Duration.ofSeconds(14);
  private static final Duration VENDOR_LIMIT = Duration.ofSeconds(24);

  @Bean
  CustomerData customerData(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new ApplicationClient(
        client(
            "application",
            services.application(),
            APPLICATION_LIMIT,
            services,
            bundles,
            json,
            clock),
        json);
  }

  @Bean
  Captures captures(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new DocumentClient(
        client("document", services.document(), DOCUMENT_LIMIT, services, bundles, json, clock),
        json);
  }

  @Bean
  Verification verification(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    URI integration = services.integration();
    return new IntegrationClient(
        client("integration", integration, NATIONAL_ID_LIMIT, services, bundles, json, clock),
        client("integration", integration, VENDOR_LIMIT, services, bundles, json, clock),
        json);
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
    // After half of the last 20 calls failed, calls are refused for 10 seconds (DEC-030).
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
