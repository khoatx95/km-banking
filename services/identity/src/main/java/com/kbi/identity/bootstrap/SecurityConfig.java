package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.StepTokens;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

/**
 * Keycloak tokens of services and staff, with an allow-list for each operation (SAD-001 and SAD-005
 * Security). The public keys of the step tokens are open to all.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {
  private static final String ONE = "/v1/applications/*";

  /** The steps of the new device, which only a recovery token opens (PRD-005 FR-007). */
  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  SecurityFilterChain recoverySteps(HttpSecurity http, StepTokens tokens) {
    String one = "/v1/recoveries/*";
    return stateless(http)
        .securityMatcher(
            one + "/status",
            one + "/passkey-options",
            one + "/passkeys",
            one + "/consents",
            one + "/submission",
            one + "/cancellation")
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .oauth2ResourceServer(server ->
            server
                .jwt(jwt -> jwt.decoder(TokenDecoders.recovery(tokens)))
                .authenticationEntryPoint(SecurityEvents.unauthenticated())
                .accessDeniedHandler(SecurityEvents.denied()))
        .build();
  }

  @Bean
  SecurityFilterChain api(HttpSecurity http, ServiceProperties properties, SslBundles bundles) {
    var callers = properties.callers();
    return stateless(http)
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers(
                    HttpMethod.GET, "/actuator/health", "/actuator/health/*", "/v1/keys")
                .permitAll()
                .requestMatchers("/v1/phone-verifications", "/v1/phone-verifications/**")
                .access(client(callers.onboarding()))
                .requestMatchers(HttpMethod.PUT, ONE + "/device-binding")
                .access(client(callers.onboarding()))
                .requestMatchers(HttpMethod.POST, ONE + "/passkey-options", ONE + "/passkeys")
                .access(client(callers.onboarding()))
                .requestMatchers(HttpMethod.POST, ONE + "/challenges", ONE + "/step-tokens")
                .access(client(callers.bff()))
                .requestMatchers(
                    HttpMethod.POST,
                    ONE + "/authentication-challenges",
                    ONE + "/authentications",
                    "/v1/recovery-verifications",
                    "/v1/recovery-verifications/*/attempts",
                    "/v1/credential-suspensions",
                    "/v1/recoveries",
                    "/v1/recoveries/*/challenges",
                    "/v1/recoveries/*/tokens",
                    ONE + "/recovery-challenges",
                    ONE + "/recovery-confirmations",
                    ONE + "/recovery-objections")
                .access(client(callers.bff()))
                .requestMatchers(HttpMethod.GET, "/v1/recoveries/*")
                .access(client(callers.recoveryRecord()))
                .requestMatchers(
                    HttpMethod.POST, "/v1/support-suspensions", "/v1/support-objections")
                .hasRole("support")
                .requestMatchers(HttpMethod.GET, ONE + "/phone-owner-check")
                .access(client(callers.ownerCheck()))
                .requestMatchers(HttpMethod.GET, ONE + "/contact")
                .access(client(callers.contact()))
                .requestMatchers(HttpMethod.POST, "/v1/dead-letter-replays")
                .hasRole("operator")
                .anyRequest()
                .denyAll())
        .oauth2ResourceServer(server ->
            server
                .jwt(jwt ->
                    jwt.decoder(TokenDecoders.keycloak(properties.security(), bundles))
                        .jwtAuthenticationConverter(roles()))
                .authenticationEntryPoint(SecurityEvents.unauthenticated())
                .accessDeniedHandler(SecurityEvents.denied()))
        .build();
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
