package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.StepTokens;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.text.ParseException;
import java.util.List;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Checks signature, issuer, audience and expiry of the tokens of services and operators. */
final class TokenDecoders {
  private static final String AUDIENCE = "identity";

  private TokenDecoders() {}

  static JwtDecoder keycloak(ServiceProperties.Security security, SslBundles bundles) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(keys(security, bundles)).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(security.issuer()), audience()));
    return decoder;
  }

  /**
   * The recovery tokens that identity signs itself: it verifies them with its own key, so no
   * request needs another. Only a token with {@code rec} and without {@code app} is one.
   */
  static JwtDecoder recovery(StepTokens tokens) {
    JWKSet keys;
    try {
      keys = JWKSet.parse(tokens.publicKeys());
    } catch (ParseException broken) {
      throw new IllegalStateException("the own key set cannot be read", broken);
    }
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withJwkSource(new ImmutableJWKSet<>(keys))
            .jwsAlgorithm(SignatureAlgorithm.ES256)
            .build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(AUDIENCE),
            audience(),
            new JwtClaimValidator<String>("rec", recovery -> recovery != null),
            noApplication()));
    return decoder;
  }

  /** A JwtClaimValidator refuses an absent claim, so the absence is checked here. */
  private static OAuth2TokenValidator<Jwt> noApplication() {
    return token ->
        token.hasClaim("app")
            ? OAuth2TokenValidatorResult.failure(new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN))
            : OAuth2TokenValidatorResult.success();
  }

  private static OAuth2TokenValidator<Jwt> audience() {
    return new JwtClaimValidator<List<String>>(
        "aud", audience -> audience != null && audience.contains(AUDIENCE));
  }

  private static JWKSource<SecurityContext> keys(
      ServiceProperties.Security security, SslBundles bundles) {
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
      return JWKSourceBuilder.create(security.jwkSetUri().toURL(), retriever).build();
    } catch (MalformedURLException invalid) {
      throw new IllegalStateException("the address of a key set is not a URL", invalid);
    }
  }
}
