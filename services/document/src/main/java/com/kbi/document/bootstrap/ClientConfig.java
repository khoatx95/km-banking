package com.kbi.document.bootstrap;

import com.kbi.document.adapter.out.client.ApplicantClient;
import com.kbi.document.adapter.out.client.RecoveryClient;
import com.kbi.document.adapter.out.client.ServiceClient;
import com.kbi.document.adapter.out.client.ServiceTokens;
import com.kbi.document.adapter.out.client.SignatureClient;
import com.kbi.document.application.port.out.ApplicantGateway;
import com.kbi.document.application.port.out.RecoveryGateway;
import com.kbi.document.application.port.out.SignatureGateway;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Connects the services that document calls. */
@Configuration(proxyBeanMethods = false)
class ClientConfig {
  private static final Duration APPLICATION_LIMIT = Duration.ofSeconds(5);
  // integration waits up to 10 s for the signature provider (PRD-002 providers).
  private static final Duration INTEGRATION_LIMIT = Duration.ofSeconds(12);

  @Bean
  ApplicantGateway applicants(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new ApplicantClient(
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
  RecoveryGateway recoveries(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new RecoveryClient(
        client("identity", services.identity(), APPLICATION_LIMIT, services, bundles, json, clock),
        json);
  }

  @Bean
  SignatureGateway signatures(
      ServiceProperties properties, SslBundles bundles, JsonMapper json, Clock clock) {
    var services = properties.services();
    return new SignatureClient(
        client(
            "integration",
            services.integration(),
            INTEGRATION_LIMIT,
            services,
            bundles,
            json,
            clock),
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
    return new ServiceClient(http, base, tokens, Breakers.of(audience), limit);
  }
}
