package com.kbi.audit;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** A token issuer for tests: publishes its key over HTTP and signs real tokens. */
final class Issuer {
  static final String NAME = "https://issuer.test/realms/kbi";

  private final RSAKey key;
  private final RSAKey stranger;
  private final HttpServer server;

  Issuer() {
    try {
      key = new RSAKeyGenerator(2048).keyID("test").generate();
      stranger = new RSAKeyGenerator(2048).keyID("test").generate();
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (JOSEException failed) {
      throw new IllegalStateException(failed);
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    }
    byte[] published = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
    server.createContext(
        "/keys",
        exchange -> {
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, published.length);
          exchange.getResponseBody().write(published);
          exchange.close();
        });
    server.start();
  }

  String keys() {
    return "http://localhost:" + server.getAddress().getPort() + "/keys";
  }

  /** A valid token of the subject with the roles. */
  String token(String subject, String... roles) {
    return sign(key, claims(subject, roles).build());
  }

  String expired(String subject, String... roles) {
    Instant past = Instant.now().minusSeconds(3600);
    return sign(key, claims(subject, roles).expirationTime(Date.from(past)).build());
  }

  String from(String issuer, String subject, String... roles) {
    return sign(key, claims(subject, roles).issuer(issuer).build());
  }

  String forAudience(String audience, String subject, String... roles) {
    return sign(key, claims(subject, roles).audience(audience).build());
  }

  /** Signed by a key the issuer never published. */
  String forged(String subject, String... roles) {
    return sign(stranger, claims(subject, roles).build());
  }

  /** Signed with a shared secret instead of the issuer's key. */
  String symmetric(String subject, String... roles) {
    try {
      SignedJWT token =
          new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims(subject, roles).build());
      token.sign(new MACSigner("a-shared-secret-that-is-long-enough-for-hs256"));
      return token.serialize();
    } catch (JOSEException failed) {
      throw new IllegalStateException(failed);
    }
  }

  private static JWTClaimsSet.Builder claims(String subject, String... roles) {
    return new JWTClaimsSet.Builder()
        .issuer(NAME)
        .subject(subject)
        .audience("audit")
        .issueTime(Date.from(Instant.now()))
        .expirationTime(Date.from(Instant.now().plusSeconds(300)))
        .claim("realm_access", Map.of("roles", List.of(roles)));
  }

  private static String sign(RSAKey with, JWTClaimsSet claims) {
    try {
      SignedJWT token =
          new SignedJWT(
              new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(with.getKeyID()).build(), claims);
      token.sign(new RSASSASigner(with));
      return token.serialize();
    } catch (JOSEException failed) {
      throw new IllegalStateException(failed);
    }
  }
}
