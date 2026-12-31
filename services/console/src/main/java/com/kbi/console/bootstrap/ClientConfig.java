package com.kbi.console.bootstrap;

import com.kbi.console.adapter.out.client.AuditClient;
import com.kbi.console.adapter.out.client.Calls;
import com.kbi.console.adapter.out.client.KeycloakIdentity;
import com.kbi.console.adapter.out.client.OnboardingClient;
import com.kbi.console.adapter.out.client.ReviewClient;
import com.kbi.console.adapter.out.client.ScreeningClient;
import com.kbi.console.adapter.out.client.ServiceCalls;
import com.kbi.console.application.port.out.Blocklists;
import com.kbi.console.application.port.out.IdentityProvider;
import com.kbi.console.application.port.out.Recoveries;
import com.kbi.console.application.port.out.Reviews;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** The calls to Keycloak and the services: TLS, time limits and one breaker for each (SAD-004). */
@Configuration(proxyBeanMethods = false)
class ClientConfig {
  @Bean
  HttpClient upstreamClient(ConsoleProperties properties, SslBundles bundles) {
    var client =
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(properties.calls().connectTimeout());
    String bundle = properties.sslBundle();
    if (bundle != null) {
      client.sslContext(bundles.getBundle(bundle).createSslContext());
    }
    return client.build();
  }

  @Bean
  IdentityProvider identityProvider(
      ConsoleProperties properties,
      HttpClient upstreamClient,
      RestClient.Builder builder,
      SslBundles bundles,
      Clock clock) {
    var keycloak = properties.keycloak();
    var client =
        new KeycloakIdentity.Client(
            keycloak.authorizationUri(),
            keycloak.tokenUri(),
            keycloak.logoutUri(),
            keycloak.redirectUri(),
            keycloak.clientId(),
            keycloak.clientSecret());
    var calls =
        calls(
            "keycloak",
            properties,
            rest(builder, upstreamClient, properties.calls().identityTimeout()));
    return new KeycloakIdentity(
        client, calls, TokenDecoders.keycloak(properties, bundles), mapper(), clock);
  }

  @Bean
  Reviews reviews(
      ConsoleProperties properties, HttpClient upstreamClient, RestClient.Builder builder) {
    var calls =
        calls(
            "review",
            properties,
            rest(builder, upstreamClient, properties.calls().serviceTimeout()));
    return new ReviewClient(new ServiceCalls(properties.services().review(), calls, mapper()));
  }

  @Bean
  Recoveries recoveries(
      ConsoleProperties properties, HttpClient upstreamClient, RestClient.Builder builder) {
    var calls =
        calls(
            "onboarding",
            properties,
            rest(builder, upstreamClient, properties.calls().serviceTimeout()));
    return new OnboardingClient(
        new ServiceCalls(properties.services().onboarding(), calls, mapper()));
  }

  @Bean
  AuditClient auditClient(
      ConsoleProperties properties, HttpClient upstreamClient, RestClient.Builder builder) {
    var calls =
        calls(
            "audit",
            properties,
            rest(builder, upstreamClient, properties.calls().serviceTimeout()));
    return new AuditClient(new ServiceCalls(properties.services().audit(), calls, mapper()));
  }

  @Bean
  Blocklists blocklists(
      ConsoleProperties properties, HttpClient upstreamClient, RestClient.Builder builder) {
    // One breaker for screening; only the calls that carry a whole list get the longer time.
    var breaker = breaker("screening", properties);
    var lists =
        new Calls(rest(builder, upstreamClient, properties.calls().serviceTimeout()), breaker);
    var files = new Calls(rest(builder, upstreamClient, properties.calls().fileTimeout()), breaker);
    URI screening = properties.services().screening();
    return new ScreeningClient(
        new ServiceCalls(screening, lists, mapper()), new ServiceCalls(screening, files, mapper()));
  }

  // The answers of others may carry more fields than the pages show.
  private static JsonMapper mapper() {
    return JsonMapper.builder().build();
  }

  /** The builder of Spring carries the observation, so every call has a span and a timer. */
  private static RestClient rest(RestClient.Builder builder, HttpClient http, Duration limit) {
    var factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(limit);
    return builder.clone().requestFactory(factory).build();
  }

  private static Calls calls(String name, ConsoleProperties properties, RestClient client) {
    return new Calls(client, breaker(name, properties));
  }

  /** After half of the last 20 calls failed, calls are refused for 10 seconds (SAD-004). */
  private static CircuitBreaker breaker(String name, ConsoleProperties properties) {
    var settings = properties.calls();
    return CircuitBreaker.of(
        name,
        CircuitBreakerConfig.custom()
            .slidingWindowSize(settings.breakerWindow())
            .minimumNumberOfCalls(settings.breakerMinimum())
            .failureRateThreshold(settings.breakerFailureRate())
            .waitDurationInOpenState(settings.breakerOpen())
            .build());
  }
}
