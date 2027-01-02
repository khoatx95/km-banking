package com.kbi.notification;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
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
import java.util.UUID;

/**
 * A token issuer for tests: publishes its key over HTTP and signs real tokens, of services (the
 * client of the token) and of people (their roles).
 */
final class Issuer {
  static final String NAME = "https://issuer.test/realms/kbi";
  static final String STEP_NAME = "identity";

  private final RSAKey key;
  private final RSAKey stranger;
  private final ECKey steps;
  private final HttpServer server;

  Issuer() {
    try {
      key = new RSAKeyGenerator(2048).keyID("test").generate();
      stranger = new RSAKeyGenerator(2048).keyID("test").generate();
      steps = new ECKeyGenerator(Curve.P_256).keyID("step").generate();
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
    byte[] stepKeys = new JWKSet(steps.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
    server.createContext(
        "/step-keys",
        exchange -> {
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, stepKeys.length);
          exchange.getResponseBody().write(stepKeys);
          exchange.close();
        });
    server.start();
  }

  String stepKeys() {
    return "http://localhost:" + server.getAddress().getPort() + "/step-keys";
  }

  /** A step token of the application, as identity issues it. */
  String step(UUID application) {
    return step(application, "notification", 300);
  }

  String step(UUID application, String audience, long seconds) {
    // One reading of the clock: times are sent in whole seconds, so a second that starts between
    // two readings would make the token live a second longer than asked, past the allowed limit.
    Instant now = Instant.now();
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(STEP_NAME)
            .subject("subject")
            .audience(audience)
            .claim("app", application.toString())
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(seconds)))
            .build();
    try {
      SignedJWT token =
          new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID("step").build(), claims);
      token.sign(new ECDSASigner(steps));
      return token.serialize();
    } catch (JOSEException failed) {
      throw new IllegalStateException(failed);
    }
  }

  /** A recovery token of the recovery, as identity issues it: it names no application. */
  String recovery(UUID recovery) {
    Instant now = Instant.now();
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(STEP_NAME)
            .subject("subject")
            .audience("notification")
            .claim("rec", recovery.toString())
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(300)))
            .build();
    try {
      SignedJWT token =
          new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID("step").build(), claims);
      token.sign(new ECDSASigner(steps));
      return token.serialize();
    } catch (JOSEException failed) {
      throw new IllegalStateException(failed);
    }
  }

  String keys() {
    return "http://localhost:" + server.getAddress().getPort() + "/keys";
  }

  /** A valid service token of the client. */
  String service(String client) {
    return sign(key, serviceClaims(client).build());
  }

  /** A valid token of a person with the roles. */
  String person(String subject, String... roles) {
    return sign(
        key,
        claims(subject)
            .claim("azp", "staff-console")
            .claim("realm_access", Map.of("roles", List.of(roles)))
            .build());
  }

  String expired(String client) {
    Instant past = Instant.now().minusSeconds(3600);
    return sign(key, serviceClaims(client).expirationTime(Date.from(past)).build());
  }

  String from(String issuer, String client) {
    return sign(key, serviceClaims(client).issuer(issuer).build());
  }

  String forAudience(String audience, String client) {
    return sign(key, serviceClaims(client).audience(audience).build());
  }

  /** Signed by a key the issuer never published. */
  String forged(String client) {
    return sign(stranger, serviceClaims(client).build());
  }

  /** Signed with a shared secret instead of the issuer's key. */
  String symmetric(String client) {
    try {
      SignedJWT token =
          new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), serviceClaims(client).build());
      token.sign(new MACSigner("a-shared-secret-that-is-long-enough-for-hs256"));
      return token.serialize();
    } catch (JOSEException failed) {
      throw new IllegalStateException(failed);
    }
  }

  private static JWTClaimsSet.Builder serviceClaims(String client) {
    return claims("service-account-" + client).claim("azp", client);
  }

  private static JWTClaimsSet.Builder claims(String subject) {
    return new JWTClaimsSet.Builder()
        .issuer(NAME)
        .subject(subject)
        .audience("notification")
        .issueTime(Date.from(Instant.now()))
        .expirationTime(Date.from(Instant.now().plusSeconds(300)));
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
