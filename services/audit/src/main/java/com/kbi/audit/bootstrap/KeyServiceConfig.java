package com.kbi.audit.bootstrap;

import com.kbi.audit.adapter.out.kms.KeyServiceLogin;
import com.kbi.audit.adapter.out.kms.OpenBaoSigningKey;
import com.kbi.audit.application.port.out.SigningKey;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** The connection to the key service, with timeouts and a circuit breaker (DEC-013 K7). */
@Configuration(proxyBeanMethods = false)
class KeyServiceConfig {

  @Bean
  CircuitBreaker keyServiceBreaker() {
    return CircuitBreaker.of(
        "key-service",
        CircuitBreakerConfig.custom()
            .slidingWindowSize(10)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(30))
            .permittedNumberOfCallsInHalfOpenState(2)
            .build());
  }

  @Bean
  SigningKey signingKey(
      RestClient.Builder builder,
      CircuitBreaker keyServiceBreaker,
      AuditProperties properties,
      SslBundles bundles) {
    var service = properties.keyService();
    HttpClient.Builder http = HttpClient.newBuilder().connectTimeout(service.connectTimeout());
    String bundle = service.sslBundle();
    if (bundle != null) {
      http.sslContext(bundles.getBundle(bundle).createSslContext());
    }
    JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http.build());
    requests.setReadTimeout(service.readTimeout());
    return new OpenBaoSigningKey(
        builder.baseUrl(service.url()).requestFactory(requests).build(),
        keyServiceBreaker,
        new KeyServiceLogin(service.roleId(), service.secretId(), service.keyName()));
  }
}
