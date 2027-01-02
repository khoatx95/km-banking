package com.kbi.onboarding.bootstrap;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Checks signature, issuer, audience and expiry of the two kinds of token. */
final class TokenDecoders {
  private static final String AUDIENCE = "onboarding";

  /** The longest life of a step token (PRD-001 FR-012). */
  private static final Duration STEP_LIFETIME = Duration.ofMinutes(5);

  private TokenDecoders() {}

  static JwtDecoder keycloak(ServiceProperties.Security security, SslBundles bundles) {
    var issuer = security.keycloak();
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withJwkSource(keys(issuer, security, bundles)).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(issuer.issuer()), audience()));
    return decoder;
  }

  /**
   * ES256 only, naming its application or a recovery, and living five minutes at most. A recovery
   * token names no application, so every step answers it as it answers another application (SAD-005
   * onboarding).
   */
  static JwtDecoder step(ServiceProperties.Security security, SslBundles bundles) {
    var issuer = security.step();
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withJwkSource(keys(issuer, security, bundles))
            .jwsAlgorithm(SignatureAlgorithm.ES256)
            .build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(issuer.issuer()),
            audience(),
            namesApplicationOrRecovery(),
            shortLived()));
    return decoder;
  }

  private static OAuth2TokenValidator<Jwt> audience() {
    return new JwtClaimValidator<List<String>>(
        "aud", audience -> audience != null && audience.contains(AUDIENCE));
  }

  private static OAuth2TokenValidator<Jwt> namesApplicationOrRecovery() {
    return token -> {
      String application = token.getClaimAsString("app");
      String recovery = token.getClaimAsString("rec");
      boolean named = given(application) || given(recovery);
      return named
          ? OAuth2TokenValidatorResult.success()
          : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
    };
  }

  private static boolean given(@Nullable String claim) {
    return claim != null && !claim.isEmpty();
  }

  private static OAuth2TokenValidator<Jwt> shortLived() {
    return token -> {
      var issued = token.getIssuedAt();
      var expires = token.getExpiresAt();
      boolean brief =
          issued != null
              && expires != null
              && Duration.between(issued, expires).compareTo(STEP_LIFETIME) <= 0;
      return brief
          ? OAuth2TokenValidatorResult.success()
          : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
    };
  }

  private static JWKSource<SecurityContext> keys(
      ServiceProperties.Issuer issuer, ServiceProperties.Security security, SslBundles bundles) {
    String bundle = security.sslBundle();
    DefaultResourceRetriever retriever =
        new DefaultResourceRetriever(
            2000,
            5000,
            1 << 20,
            true,
            bundle == null
                ? null
                : bundles.getBundle(bundle).createSslContext().getSocketFactory());
    try {
      return JWKSourceBuilder.create(issuer.jwkSetUri().toURL(), retriever).build();
    } catch (MalformedURLException invalid) {
      throw new IllegalStateException("the address of a key set is not a URL", invalid);
    }
  }
}
