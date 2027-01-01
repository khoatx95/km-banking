package com.kbi.review.bootstrap;

import com.kbi.review.adapter.out.client.DocumentClient;
import com.kbi.review.adapter.out.client.FindingsClient;
import com.kbi.review.adapter.out.client.ServiceClient;
import com.kbi.review.adapter.out.client.ServiceTokens;
import com.kbi.review.application.port.out.Files;
import com.kbi.review.application.port.out.Findings;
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

/** Connects the services that review calls. */
@Configuration(proxyBeanMethods = false)
class ClientConfig {
  private static final Duration LIMIT = Duration.ofSeconds(5);

  @Bean
  Findings findings(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new FindingsClient(
        client("risk", services.risk(), LIMIT, services, bundles, json, clock),
        client("ekyc", services.ekyc(), LIMIT, services, bundles, json, clock),
        client("screening", services.screening(), LIMIT, services, bundles, json, clock),
        json);
  }

  @Bean
  Files files(ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new DocumentClient(
        client("document", services.document(), LIMIT, services, bundles, json, clock), json);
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
    // After half of the last 20 calls failed, calls are refused for 10 seconds (DEC-032).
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
