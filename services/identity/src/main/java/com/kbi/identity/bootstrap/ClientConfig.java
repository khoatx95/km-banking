package com.kbi.identity.bootstrap;

import com.kbi.identity.adapter.out.client.ApplicationConsentClient;
import com.kbi.identity.adapter.out.client.CustomerDataClient;
import com.kbi.identity.adapter.out.client.IntegrationClient;
import com.kbi.identity.adapter.out.client.ServiceClient;
import com.kbi.identity.adapter.out.client.ServiceTokens;
import com.kbi.identity.application.port.out.ConsentGateway;
import com.kbi.identity.application.port.out.CustomerDataGateway;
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

/** Connects the services that identity calls. */
@Configuration(proxyBeanMethods = false)
class ClientConfig {

  @Bean
  CustomerDataGateway customerData(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new CustomerDataClient(
        client("application", services.application(), services, bundles, json, clock), json);
  }

  @Bean
  ConsentGateway consents(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new ApplicationConsentClient(
        client("application", services.application(), services, bundles, json, clock), json);
  }

  @Bean
  IntegrationClient integration(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new IntegrationClient(
        client("integration", services.integration(), services, bundles, json, clock), json);
  }

  private static ServiceClient client(
      String audience,
      URI base,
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
    // After half of the last 20 calls failed, calls are refused for 10 seconds (DEC-027).
    var breaker =
        CircuitBreaker.of(
            audience,
            CircuitBreakerConfig.custom()
                .slidingWindowSize(20)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .build());
    return new ServiceClient(http, base, tokens, breaker);
  }
}
