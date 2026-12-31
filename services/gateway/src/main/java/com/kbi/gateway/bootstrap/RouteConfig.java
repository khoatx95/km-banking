package com.kbi.gateway.bootstrap;

import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.rewritePath;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.cloud.gateway.server.mvc.predicate.GatewayRequestPredicates.path;

import com.kbi.gateway.adapter.in.web.ForwardingHeaders;
import com.kbi.gateway.adapter.out.client.UpstreamExchange;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import javax.net.ssl.SSLContext;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.cloud.gateway.server.mvc.config.GatewayMvcProperties;
import org.springframework.cloud.gateway.server.mvc.handler.ProxyExchange;
import org.springframework.cloud.gateway.server.mvc.handler.RestClientProxyExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

/** Exactly two routes; every other path has no resource and is answered with 404. */
@Configuration(proxyBeanMethods = false)
class RouteConfig {
  @Bean
  RouterFunction<ServerResponse> appRoute(GatewayProperties properties) {
    return route("app")
        .route(path("/api/v1/**"), http())
        .before(uri(properties.upstreams().app()))
        .before(rewritePath("/api/(?<rest>.*)", "/${rest}"))
        .build();
  }

  @Bean
  RouterFunction<ServerResponse> consoleRoute(GatewayProperties properties) {
    return route("console")
        .route(path("/console/**"), http())
        .before(uri(properties.upstreams().console()))
        .build();
  }

  @Bean
  ForwardingHeaders forwardingHeaders() {
    return new ForwardingHeaders();
  }

  @Bean
  ProxyExchange proxyExchange(
      RestClient.Builder builder,
      GatewayMvcProperties library,
      GatewayProperties properties,
      SslBundles bundles) {
    var calls = properties.calls();
    String bundle = properties.upstreams().sslBundle();
    var client =
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(calls.connectTimeout());
    if (bundle != null) {
      SSLContext context = bundles.getBundle(bundle).createSslContext();
      client.sslContext(context);
    }
    HttpClient connections = client.build();
    var breakerConfig =
        CircuitBreakerConfig.custom()
            .slidingWindowSize(calls.breakerWindow())
            .minimumNumberOfCalls(calls.breakerMinimum())
            .failureRateThreshold(calls.breakerFailureRate())
            .waitDurationInOpenState(calls.breakerOpen())
            .build();
    URI app = properties.upstreams().app();
    URI console = properties.upstreams().console();
    return new UpstreamExchange(
        exchange(builder.clone(), connections, calls.stepTimeout(), library),
        exchange(builder.clone(), connections, calls.fileTimeout(), library),
        calls.fileBytes(),
        Map.of(
            app.getAuthority(),
            CircuitBreaker.of("app", breakerConfig),
            console.getAuthority(),
            CircuitBreaker.of("console", breakerConfig)));
  }

  private static ProxyExchange exchange(
      RestClient.Builder builder,
      HttpClient connections,
      Duration limit,
      GatewayMvcProperties library) {
    var factory = new JdkClientHttpRequestFactory(connections);
    factory.setReadTimeout(limit);
    return new RestClientProxyExchange(builder.requestFactory(factory).build(), library);
  }
}
