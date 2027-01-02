package com.kbi.application.bootstrap;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

/**
 * Keycloak tokens: services are known by the client their token was issued to, operators by their
 * role (SAD-001 Security).
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {
  private static final String APPLICATION = "/v1/applications/*/";

  @Bean
  SecurityFilterChain api(HttpSecurity http, ServiceProperties properties) throws Exception {
    var callers = properties.callers();
    List<String> writers =
        Stream.concat(callers.chipWriters().stream(), callers.customerWriters().stream()).toList();
    // Requests with a bearer token are exempt from the CSRF check, which the resource server sets.
    // Every other state-changing request has no credential and is refused; the token cookie keeps
    // that refusal from creating a session.
    return http.csrf(csrf -> csrf.csrfTokenRepository(new CookieCsrfTokenRepository()))
        .exceptionHandling(errors -> errors.accessDeniedHandler(SecurityEvents.denied()))
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers("/actuator/health", "/actuator/health/*")
                .permitAll()
                .requestMatchers(HttpMethod.POST, APPLICATION + "consents")
                .access(client(callers.consentWriters()))
                .requestMatchers(HttpMethod.POST, APPLICATION + "recovery-consents")
                .access(client(callers.recoveryConsentWriters()))
                .requestMatchers(HttpMethod.GET, APPLICATION + "consents")
                .access(client(callers.readers()))
                .requestMatchers(HttpMethod.POST, APPLICATION + "data-versions")
                .access(client(writers))
                .requestMatchers(HttpMethod.GET, APPLICATION + "data-versions")
                .access(client(callers.historyReaders()))
                .requestMatchers(HttpMethod.GET, APPLICATION + "data")
                .access(client(callers.readers()))
                .requestMatchers(HttpMethod.POST, "/v1/dead-letter-replays")
                .hasRole("operator")
                .anyRequest()
                .denyAll())
        .oauth2ResourceServer(server ->
            server
                .jwt(jwt -> jwt.jwtAuthenticationConverter(roles()))
                .authenticationEntryPoint(SecurityEvents.unauthenticated())
                .accessDeniedHandler(SecurityEvents.denied()))
        .build();
  }

  @Bean
  JwtDecoder jwtDecoder(ServiceProperties properties, SslBundles bundles)
      throws MalformedURLException {
    var security = properties.security();
    String bundle = security.sslBundle();
    DefaultResourceRetriever keys =
        new DefaultResourceRetriever(
            2000,
            5000,
            1 << 20,
            true,
            bundle == null
                ? null
                : bundles.getBundle(bundle).createSslContext().getSocketFactory());
    JWKSource<SecurityContext> published =
        JWKSourceBuilder.create(security.jwkSetUri().toURL(), keys).build();
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(published).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(security.issuer()),
            new JwtClaimValidator<List<String>>(
                "aud", audience -> audience != null && audience.contains(security.audience()))));
    return decoder;
  }

  /** A service token of one of the clients; a person's token never counts as one. */
  private static AuthorizationManager<RequestAuthorizationContext> client(List<String> clients) {
    return (authentication, context) -> {
      boolean allowed =
          authentication.get() instanceof JwtAuthenticationToken token
              && clients.contains(token.getToken().getClaimAsString("azp"));
      return new AuthorizationDecision(allowed);
    };
  }

  private static JwtAuthenticationConverter roles() {
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::authorities);
    return converter;
  }

  private static Collection<GrantedAuthority> authorities(Jwt token) {
    Collection<GrantedAuthority> authorities = new ArrayList<>();
    Map<String, Object> access = token.getClaimAsMap("realm_access");
    if (access != null && access.get("roles") instanceof List<?> roles) {
      roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
    }
    return authorities;
  }
}
