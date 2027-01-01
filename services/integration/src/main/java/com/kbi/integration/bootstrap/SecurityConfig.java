package com.kbi.integration.bootstrap;

import com.kbi.integration.domain.Operation;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import jakarta.servlet.http.HttpServletRequest;
import java.net.MalformedURLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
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
 * role. Which service may call which operation is fixed by PRD-002 (SAD-002 Security).
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {
  /** The path of each operation. */
  private static final Map<Operation, String> PATHS =
      Map.ofEntries(
          Map.entry(Operation.VERIFY_CHIP, "/v1/national-id/chip-verifications"),
          Map.entry(Operation.READ_IDENTITY, "/v1/national-id/identity-data"),
          Map.entry(Operation.EXTRACT_TEXT, "/v1/ekyc-vendor/text-extractions"),
          Map.entry(Operation.MATCH_FACES, "/v1/ekyc-vendor/face-matches"),
          Map.entry(Operation.DETECT_ATTACK, "/v1/ekyc-vendor/attack-detections"),
          Map.entry(Operation.SEARCH_WATCHLISTS, "/v1/watchlist/searches"),
          Map.entry(Operation.CHECK_SIM_OWNER, "/v1/telco/sim-owner-checks"),
          Map.entry(Operation.SEND_SMS, "/v1/telco/sms"),
          Map.entry(Operation.SEND_PUSH, "/v1/push/messages"),
          Map.entry(Operation.SEND_EMAIL, "/v1/email/messages"),
          Map.entry(Operation.FIND_CUSTOMER, "/v1/core-banking/customer-searches"),
          Map.entry(Operation.FIND_BY_REFERENCE, "/v1/core-banking/reference-searches"),
          Map.entry(Operation.CREATE_CUSTOMER, "/v1/core-banking/customers"),
          Map.entry(Operation.CREATE_ACCOUNT, "/v1/core-banking/accounts"),
          Map.entry(Operation.CLOSE_RECORDS, "/v1/core-banking/closures"),
          Map.entry(Operation.START_SIGNING, "/v1/e-signature/signings"),
          Map.entry(Operation.GET_EVIDENCE, "/v1/e-signature/evidence-requests"));

  private static final String CALLBACKS = "/v1/callbacks/";

  /** The header of a provider's signature, which a browser cannot add to a cross-site request. */
  private static final String SIGNATURE = "X-Provider-Signature";

  /** Methods that change nothing and need no CSRF check. */
  private static final Set<String> SAFE = Set.of("GET", "HEAD", "TRACE", "OPTIONS");

  /**
   * Whether a request needs the CSRF check: every state-changing one, but a provider callback that
   * carries its signature header and no cookie.
   */
  private static boolean needsCsrfCheck(HttpServletRequest request) {
    boolean signedCallback =
        request.getRequestURI().startsWith(request.getContextPath() + CALLBACKS)
            && request.getHeader(SIGNATURE) != null
            && request.getHeader(HttpHeaders.COOKIE) == null;
    return !SAFE.contains(request.getMethod()) && !signedCallback;
  }

  @Bean
  SecurityFilterChain api(HttpSecurity http) throws Exception {
    // Requests with a bearer token are exempt from the CSRF check, which the resource server sets.
    // Every other state-changing request has no credential and is refused; the token cookie keeps
    // that refusal from creating a session. A provider callback has no token and no cookie: its
    // signature header is its defence, and the signature over its body is checked before anything
    // happens.
    return http.csrf(csrf ->
            csrf.csrfTokenRepository(new CookieCsrfTokenRepository())
                .requireCsrfProtectionMatcher(SecurityConfig::needsCsrfCheck))
        .exceptionHandling(errors -> errors.accessDeniedHandler(SecurityEvents.denied()))
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(requests -> {
          requests
              .requestMatchers("/actuator/health", "/actuator/health/*")
              .permitAll()
              .requestMatchers(HttpMethod.POST, "/v1/callbacks/e-signature")
              .permitAll()
              .requestMatchers(HttpMethod.POST, "/v1/dead-letter-replays")
              .hasRole("operator");
          for (Operation operation : Operation.values()) {
            requests
                .requestMatchers(HttpMethod.POST, Objects.requireNonNull(PATHS.get(operation)))
                .access(client(operation.callers()));
          }
          requests.anyRequest().denyAll();
        })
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
  private static AuthorizationManager<RequestAuthorizationContext> client(Set<String> clients) {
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
