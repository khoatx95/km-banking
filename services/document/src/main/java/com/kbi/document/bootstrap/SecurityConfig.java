package com.kbi.document.bootstrap;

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
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

/**
 * Two kinds of token: the step token of the customer for the upload and the terms, and Keycloak
 * tokens of services and staff with an allow-list for each operation (SAD-001).
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {
  @Bean
  @Order(1)
  SecurityFilterChain applicant(HttpSecurity http, ServiceProperties properties, SslBundles all) {
    var paths = PathPatternRequestMatcher.withDefaults();
    return stateless(
            http.securityMatcher(
                new OrRequestMatcher(
                    paths.matcher(HttpMethod.PUT, "/v1/applications/*/files/*"),
                    paths.matcher(HttpMethod.PUT, "/v1/recoveries/*/files/*"),
                    paths.matcher(HttpMethod.GET, "/v1/applications/*/terms/*"))))
        .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
        .oauth2ResourceServer(server ->
            server
                .jwt(jwt -> jwt.decoder(TokenDecoders.step(properties.security(), all)))
                .authenticationEntryPoint(SecurityEvents.unauthenticated())
                .accessDeniedHandler(SecurityEvents.denied()))
        .build();
  }

  @Bean
  @Order(2)
  SecurityFilterChain api(HttpSecurity http, ServiceProperties properties, SslBundles bundles) {
    var callers = properties.callers();
    return stateless(http)
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/*")
                .permitAll()
                .requestMatchers(
                    HttpMethod.GET, "/v1/applications/*/files", "/v1/recoveries/*/files")
                .access(client(callers.readers()))
                .requestMatchers(HttpMethod.POST, "/v1/read-grants")
                .access(client(callers.readers()))
                .requestMatchers(HttpMethod.GET, "/v1/read-grants/*/content")
                .access(client(callers.content()))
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
    var tokens = new CookieCsrfTokenRepository();
    tokens.setCookieCustomizer(cookie -> cookie.sameSite("Strict"));
    return http.csrf(csrf -> csrf.csrfTokenRepository(tokens))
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
