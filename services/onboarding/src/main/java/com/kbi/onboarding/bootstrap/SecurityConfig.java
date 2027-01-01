package com.kbi.onboarding.bootstrap;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

/**
 * Two kinds of token: the customer's step token of the identity service for the steps of one
 * application, and Keycloak tokens for the BFF and operators (SAD-001 Security).
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {
  private static final String ONE = "/v1/applications/*";

  @Bean
  @Order(1)
  SecurityFilterChain customerApi(HttpSecurity http, ServiceProperties properties, SslBundles all) {
    var matchers = CustomerPaths.matchers(ONE);
    return stateless(http.securityMatcher(matchers))
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .oauth2ResourceServer(server ->
            server
                .jwt(jwt -> jwt.decoder(stepTokens(properties, all)))
                .authenticationEntryPoint(SecurityEvents.unauthenticated())
                .accessDeniedHandler(SecurityEvents.denied()))
        .build();
  }

  @Bean
  @Order(2)
  SecurityFilterChain serviceApi(HttpSecurity http, ServiceProperties properties, SslBundles all) {
    var bff = client(properties.callers().bff());
    JwtDecoder decoder = serviceTokens(properties, all);
    return stateless(http)
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers("/actuator/health", "/actuator/health/*")
                .permitAll()
                .requestMatchers(
                    HttpMethod.POST,
                    "/v1/phone-verifications",
                    "/v1/phone-verifications/*/attempts",
                    "/v1/applications")
                .access(bff)
                .requestMatchers(
                    HttpMethod.POST,
                    ONE + "/retries",
                    ONE + "/abandonments",
                    "/v1/dead-letter-replays")
                .hasRole("operator")
                .requestMatchers(HttpMethod.GET, "/v1/applications")
                .hasRole("operator")
                .anyRequest()
                .denyAll())
        .oauth2ResourceServer(server ->
            server
                .jwt(jwt -> jwt.decoder(decoder).jwtAuthenticationConverter(roles()))
                .authenticationEntryPoint(SecurityEvents.unauthenticated())
                .accessDeniedHandler(SecurityEvents.denied()))
        .build();
  }

  private static JwtDecoder stepTokens(ServiceProperties properties, SslBundles bundles) {
    return TokenDecoders.step(properties.security(), bundles);
  }

  private static JwtDecoder serviceTokens(ServiceProperties properties, SslBundles bundles) {
    return TokenDecoders.keycloak(properties.security(), bundles);
  }

  /**
   * Requests with a bearer token are exempt from the CSRF check, which the resource server sets.
   * Every other state-changing request has no credential and is refused; the token cookie keeps
   * that refusal from creating a session.
   */
  private static HttpSecurity stateless(HttpSecurity http) {
    return http.csrf(csrf -> csrf.csrfTokenRepository(new CookieCsrfTokenRepository()))
        .exceptionHandling(errors -> errors.accessDeniedHandler(SecurityEvents.denied()))
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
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
