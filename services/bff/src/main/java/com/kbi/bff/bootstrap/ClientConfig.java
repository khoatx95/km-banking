package com.kbi.bff.bootstrap;

import com.kbi.bff.adapter.out.client.HttpOwners;
import com.kbi.bff.adapter.out.client.ServiceTokens;
import com.kbi.bff.application.port.out.Owners;
import com.kbi.bff.domain.Owner;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** The calls to the owners: TLS, time limits and one breaker for each (SAD-004). */
@Configuration(proxyBeanMethods = false)
class ClientConfig {
  @Bean
  Owners owners(
      BffProperties properties,
      SslBundles bundles,
      RestClient.Builder builder,
      JsonMapper json,
      Clock clock) {
    var services = properties.services();
    var calls = properties.calls();
    var client =
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(calls.connectTimeout());
    String bundle = services.sslBundle();
    if (bundle != null) {
      client.sslContext(bundles.getBundle(bundle).createSslContext());
    }
    HttpClient http = client.build();
    Map<Owner, HttpOwners.Upstream> upstreams =
        Map.of(
            Owner.ONBOARDING,
            upstream(
                Owner.ONBOARDING,
                services.onboarding(),
                calls,
                tokens(Owner.ONBOARDING, services, http, json, clock)),
            Owner.IDENTITY,
            upstream(
                Owner.IDENTITY,
                services.identity(),
                calls,
                tokens(Owner.IDENTITY, services, http, json, clock)),
            Owner.DOCUMENT,
            upstream(Owner.DOCUMENT, services.document(), calls, null),
            Owner.NOTIFICATION,
            upstream(Owner.NOTIFICATION, services.notification(), calls, null));
    return new HttpOwners(
        upstreams,
        rest(builder, http, calls.stepTimeout()),
        rest(builder, http, calls.fileTimeout()),
        json);
  }

  /** The builder of Spring carries the observation, so every call has a span and a timer. */
  private static RestClient rest(RestClient.Builder builder, HttpClient http, Duration limit) {
    var factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(limit);
    return builder.clone().requestFactory(factory).build();
  }

  private static ServiceTokens tokens(
      Owner owner, BffProperties.Services services, HttpClient http, JsonMapper json, Clock clock) {
    var grant =
        new ServiceTokens.Grant(
            services.tokenUri(), services.clientId(), services.clientSecret(), name(owner));
    return new ServiceTokens(grant, http, json, clock);
  }

  /** After half of the last 20 calls failed, calls are refused for 10 seconds (SAD-004). */
  private static HttpOwners.Upstream upstream(
      Owner owner, URI base, BffProperties.Calls calls, @Nullable ServiceTokens tokens) {
    var breaker =
        CircuitBreaker.of(
            name(owner),
            CircuitBreakerConfig.custom()
                .slidingWindowSize(calls.breakerWindow())
                .minimumNumberOfCalls(calls.breakerMinimum())
                .failureRateThreshold(calls.breakerFailureRate())
                .waitDurationInOpenState(calls.breakerOpen())
                .build());
    return new HttpOwners.Upstream(base, breaker, tokens);
  }

  private static String name(Owner owner) {
    return owner.name().toLowerCase(Locale.ROOT);
  }
}
