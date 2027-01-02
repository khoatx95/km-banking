package com.kbi.onboarding;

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
  private final ECKey stepKey;
  private final ECKey stepStranger;
  private final HttpServer server;

  Issuer() {
    try {
      key = new RSAKeyGenerator(2048).keyID("test").generate();
      stranger = new RSAKeyGenerator(2048).keyID("test").generate();
      stepKey = new ECKeyGenerator(Curve.P_256).keyID("step").generate();
      stepStranger = new ECKeyGenerator(Curve.P_256).keyID("step").generate();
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
    byte[] steps = new JWKSet(stepKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
    server.createContext(
        "/step-keys",
        exchange -> {
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, steps.length);
          exchange.getResponseBody().write(steps);
          exchange.close();
        });
    server.start();
  }

  String keys() {
    return "http://localhost:" + server.getAddress().getPort() + "/keys";
  }

  String stepKeys() {
    return "http://localhost:" + server.getAddress().getPort() + "/step-keys";
  }

  /** A valid step token of the customer for the application. */
  String step(UUID application) {
    return signStep(stepKey, stepClaims(application).build());
  }

  /** A step token that lives longer than five minutes. */
  String longLivedStep(UUID application) {
    return signStep(
        stepKey,
        stepClaims(application).expirationTime(Date.from(Instant.now().plusSeconds(3600))).build());
  }

  String expiredStep(UUID application) {
    Instant past = Instant.now().minusSeconds(600);
    return signStep(
        stepKey,
        stepClaims(application)
            .issueTime(Date.from(past))
            .expirationTime(Date.from(past.plusSeconds(60)))
            .build());
  }

  String forgedStep(UUID application) {
    return signStep(stepStranger, stepClaims(application).build());
  }

  String stepWithoutApplication() {
    return signStep(stepKey, stepClaims(UUID.randomUUID()).claim("app", null).build());
  }

  /** A recovery token as identity issues it: it names no application (PRD-005 FR-007). */
  String recovery(UUID recovery) {
    return signStep(
        stepKey,
        stepClaims(UUID.randomUUID())
            .claim("app", null)
            .claim("rec", recovery.toString())
            .subject(recovery.toString())
            .build());
  }

  String stepFor(UUID application, String audience) {
    return signStep(stepKey, stepClaims(application).audience(audience).build());
  }

  private static JWTClaimsSet.Builder stepClaims(UUID application) {
    return new JWTClaimsSet.Builder()
        .issuer(STEP_NAME)
        .subject("customer")
        .audience("onboarding")
        .claim("app", application.toString())
        .issueTime(Date.from(Instant.now()))
        .expirationTime(Date.from(Instant.now().plusSeconds(240)));
  }

  private static String signStep(ECKey with, JWTClaimsSet claims) {
    try {
      SignedJWT token =
          new SignedJWT(
              new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(with.getKeyID()).build(), claims);
      token.sign(new ECDSASigner(with));
      return token.serialize();
    } catch (JOSEException failed) {
      throw new IllegalStateException(failed);
    }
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
        .audience("onboarding")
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
