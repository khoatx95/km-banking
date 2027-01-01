package com.kbi.notification.bootstrap;

import com.kbi.notification.adapter.out.client.ContactClient;
import com.kbi.notification.adapter.out.client.MessagingClient;
import com.kbi.notification.adapter.out.client.ServiceClient;
import com.kbi.notification.adapter.out.client.ServiceTokens;
import com.kbi.notification.application.port.out.Contacts;
import com.kbi.notification.application.port.out.Gateway;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Connects the services that notification calls. */
@Configuration(proxyBeanMethods = false)
class ClientConfig {
  private static final Duration READ_LIMIT = Duration.ofSeconds(5);

  /** Longer than the total limit integration has for a message (SAD-002). */
  private static final Duration SEND_LIMIT = Duration.ofSeconds(15);

  /** After half of the last 20 calls failed, calls are refused for 10 seconds (DEC-034). */
  @Bean
  CircuitBreakerRegistry breakers() {
    return CircuitBreakerRegistry.of(
        CircuitBreakerConfig.custom()
            .slidingWindowSize(20)
            .minimumNumberOfCalls(10)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(10))
            .build());
  }

  @Bean
  Contacts contacts(
      ServiceProperties properties,
      SslBundles bundles,
      JsonMapper json,
      Clock clock,
      CircuitBreakerRegistry breakers) {
    var services = properties.services();
    return new ContactClient(
        connection("identity", services, bundles, json, clock)
            .client(services.identity(), breakers.circuitBreaker("identity"), READ_LIMIT),
        connection("application", services, bundles, json, clock)
            .client(services.application(), breakers.circuitBreaker("application"), READ_LIMIT),
        json);
  }

  @Bean
  Gateway gateway(
      ServiceProperties properties,
      SslBundles bundles,
      JsonMapper json,
      Clock clock,
      CircuitBreakerRegistry breakers) {
    var services = properties.services();
    var integration = connection("integration", services, bundles, json, clock);
    URI base = services.integration();
    var channels =
        new MessagingClient.Channels(
            integration.client(base, breakers.circuitBreaker("push"), SEND_LIMIT),
            integration.client(base, breakers.circuitBreaker("sms"), SEND_LIMIT),
            integration.client(base, breakers.circuitBreaker("email"), SEND_LIMIT));
    return new MessagingClient(channels, json);
  }

  /** The connections and tokens for the calls to one service. */
  private record Connection(HttpClient http, ServiceTokens tokens) {
    ServiceClient client(URI base, CircuitBreaker breaker, Duration limit) {
      return new ServiceClient(http, base, tokens, breaker, limit);
    }
  }

  private static Connection connection(
      String audience,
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
    return new Connection(http, new ServiceTokens(grant, http, json, clock));
  }
}
