package com.kbi.audit.bootstrap;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/** Keycloak tokens, and the roles that may call each operation (SAD-003 Security). */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {
  private static final String AUDITOR = "ROLE_auditor";
  private static final String COMPLIANCE = "ROLE_compliance";
  private static final String OPERATOR = "ROLE_operator";

  @Bean
  SecurityFilterChain api(HttpSecurity http) throws Exception {
    return http.csrf(csrf -> csrf.disable())
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers("/actuator/health", "/actuator/health/*")
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/v1/audit-entries")
                .access(anyOf(AUDITOR))
                .requestMatchers(HttpMethod.GET, "/v1/legal-holds", "/v1/legal-holds/*")
                .access(anyOf(AUDITOR, COMPLIANCE))
                .requestMatchers(HttpMethod.POST, "/v1/legal-holds", "/v1/legal-holds/*/**")
                .access(anyOf(COMPLIANCE))
                .requestMatchers(HttpMethod.POST, "/v1/dead-letter-replays")
                .access(anyOf(OPERATOR))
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
  JwtDecoder jwtDecoder(AuditProperties properties, SslBundles bundles)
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

  /** Any of the roles; a token that carries both auditor and compliance is refused outright. */
  private static AuthorizationManager<RequestAuthorizationContext> anyOf(String... roles) {
    return (authentication, context) -> {
      List<String> held =
          authentication.get().getAuthorities().stream()
              .map(GrantedAuthority::getAuthority)
              .toList();
      boolean both = held.contains(AUDITOR) && held.contains(COMPLIANCE);
      return new AuthorizationDecision(!both && List.of(roles).stream().anyMatch(held::contains));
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
