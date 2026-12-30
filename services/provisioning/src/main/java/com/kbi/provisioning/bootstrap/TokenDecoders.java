package com.kbi.provisioning.bootstrap;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import java.net.MalformedURLException;
import java.util.List;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Checks signature, issuer, audience and expiry of the tokens of services and operators. */
final class TokenDecoders {
  private static final String AUDIENCE = "provisioning";

  private TokenDecoders() {}

  static JwtDecoder keycloak(ServiceProperties.Security security, SslBundles bundles) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(keys(security, bundles)).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(security.issuer()), audience()));
    return decoder;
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
