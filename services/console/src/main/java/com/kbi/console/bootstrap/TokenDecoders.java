package com.kbi.console.bootstrap;

import com.kbi.console.adapter.out.client.IdentityClaims;
import com.kbi.console.adapter.out.client.KeycloakIdentity;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Checks signature, issuer and expiry of the tokens of a sign-in; the ID token names the client.
 */
final class TokenDecoders {
  private TokenDecoders() {}

  static KeycloakIdentity.Readers keycloak(ConsoleProperties properties, SslBundles bundles) {
    var keycloak = properties.keycloak();
    JWKSource<SecurityContext> keys = keys(properties, bundles);
    OAuth2TokenValidator<Jwt> issued = JwtValidators.createDefaultWithIssuer(keycloak.issuer());
    OAuth2TokenValidator<Jwt> forTheConsole =
        new JwtClaimValidator<List<String>>(
            "aud", audience -> audience != null && audience.contains(keycloak.clientId()));
    JwtDecoder idTokens =
        decoder(keys, new DelegatingOAuth2TokenValidator<>(issued, forTheConsole));
    JwtDecoder accessTokens = decoder(keys, issued);
    return new KeycloakIdentity.Readers(
        token -> identity(checked(idTokens, token)), token -> roles(checked(accessTokens, token)));
  }

  private static Jwt checked(JwtDecoder decoder, String token) {
    try {
      return decoder.decode(token);
    } catch (JwtException invalid) {
      throw new RefusedException(Refusal.SIGN_IN, invalid);
    }
  }

  private static IdentityClaims identity(Jwt token) {
    String subject = token.getSubject();
    Instant authenticatedAt = token.getClaimAsInstant("auth_time");
    if (subject == null || authenticatedAt == null) {
      throw new RefusedException(Refusal.SIGN_IN);
    }
    String name = token.getClaimAsString("preferred_username");
    String nonce = token.getClaimAsString("nonce");
    String level = token.getClaimAsString("acr");
    return new IdentityClaims(
        subject,
        nonce == null ? "" : nonce,
        level == null ? "" : level,
        authenticatedAt,
        name == null ? subject : name);
  }

  private static List<String> roles(Jwt token) {
    Map<String, Object> realm = token.getClaimAsMap("realm_access");
    if (realm == null || !(realm.get("roles") instanceof List<?> names)) {
      return List.of();
    }
    return names.stream().filter(String.class::isInstance).map(String.class::cast).toList();
  }

  private static JwtDecoder decoder(
      JWKSource<SecurityContext> keys, OAuth2TokenValidator<Jwt> checks) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(keys).build();
    decoder.setJwtValidator(checks);
    return decoder;
  }

  private static JWKSource<SecurityContext> keys(ConsoleProperties properties, SslBundles bundles) {
    String bundle = properties.sslBundle();
    DefaultResourceRetriever retriever =
        new DefaultResourceRetriever(
            2000,
            4000,
            1 << 20,
            true,
            bundle == null
                ? null
                : bundles.getBundle(bundle).createSslContext().getSocketFactory());
    try {
      return JWKSourceBuilder.create(properties.keycloak().jwkSetUri().toURL(), retriever).build();
    } catch (MalformedURLException invalid) {
      throw new IllegalStateException("the address of the key set is not a URL", invalid);
    }
  }
}
