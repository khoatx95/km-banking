package com.kbi.console;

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
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Keycloak as the console sees it: the key set, the code, refresh and exchange grants with their
 * checks, and the logout. Tests choose who signs in and how.
 */
final class FakeKeycloak {
  static final String ISSUER = "https://keycloak.test/realms/kbi";
  static final String SECRET = "test-only-secret";

  /** How the person of the next sign-in authenticated. */
  record Login(List<String> roles, String level, Instant authenticatedAt, String name) {}

  private record Code(Login login, String nonce, String challenge) {}

  final Upstream server = new Upstream();
  private final Map<String, Code> codes = new ConcurrentHashMap<>();
  final Set<String> ended = ConcurrentHashMap.newKeySet();
  final Map<String, Login> sessions = new ConcurrentHashMap<>();
  volatile long accessSeconds = 300;
  volatile long identitySeconds = 300;
  volatile String nonceOverride = "";
  volatile String issuer = ISSUER;
  volatile String audience = "console";
  volatile boolean unsignedByUs;
  private final RSAKey key;

  FakeKeycloak() {
    try {
      key = new RSAKeyGenerator(2048).keyID("test").generate();
    } catch (JOSEException failed) {
      throw new IllegalStateException(failed);
    }
    reset();
  }

  void reset() {
    server.reset();
    server.responder = this::answer;
    codes.clear();
    ended.clear();
    sessions.clear();
    accessSeconds = 300;
    identitySeconds = 300;
    nonceOverride = "";
    issuer = ISSUER;
    audience = "console";
    unsignedByUs = false;
  }

  /** The code of a sign-in that the person completed for the address the console gave. */
  String authorize(Map<String, String> query, Login login) {
    String code = UUID.randomUUID().toString();
    codes.put(code, new Code(login, value(query, "nonce"), value(query, "code_challenge")));
    return code;
  }

  static Map<String, String> form(String encoded) {
    return Arrays.stream(encoded.split("&"))
        .map(pair -> pair.split("=", 2))
        .collect(
            Collectors.toMap(
                pair -> URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
  }

  private static String value(Map<String, String> values, String name) {
    return Objects.requireNonNull(values.get(name), name);
  }

  private Upstream.Reply answer(Upstream.Received request) {
    if (request.path().equals("/certs")) {
      return Upstream.Reply.json(200, new JWKSet(key.toPublicJWK()).toString());
    }
    Map<String, String> form = form(request.body());
    if (!"console".equals(form.get("client_id")) || !SECRET.equals(form.get("client_secret"))) {
      return Upstream.Reply.json(401, "{\"error\":\"unauthorized_client\"}");
    }
    if (request.path().equals("/logout")) {
      ended.add(value(form, "refresh_token"));
      return Upstream.Reply.json(204, "");
    }
    return switch (value(form, "grant_type")) {
      case "authorization_code" -> code(form);
      case "refresh_token" -> refresh(form);
      default -> exchange(form);
    };
  }

  private Upstream.Reply code(Map<String, String> form) {
    Code code = codes.remove(form.get("code"));
    if (code == null || !code.challenge().equals(challenge(value(form, "code_verifier")))) {
      return invalidGrant();
    }
    String refresh = "refresh-" + UUID.randomUUID();
    sessions.put(refresh, code.login());
    var identity =
        claims(code.login())
            .audience(audience)
            .claim("nonce", nonceOverride.isEmpty() ? code.nonce() : nonceOverride)
            .claim("acr", code.login().level())
            .claim("auth_time", code.login().authenticatedAt().getEpochSecond())
            .claim("preferred_username", code.login().name())
            .expirationTime(Date.from(Instant.now().plusSeconds(identitySeconds)))
            .build();
    return tokens(code.login(), refresh, sign(identity));
  }

  private Upstream.Reply refresh(Map<String, String> form) {
    String refresh = value(form, "refresh_token");
    Login login = sessions.get(refresh);
    if (login == null || ended.contains(refresh)) {
      return invalidGrant();
    }
    return tokens(login, refresh, "");
  }

  private Upstream.Reply exchange(Map<String, String> form) {
    String audience = form.get("audience");
    if (!("aud-" + audience).equals(form.get("scope"))) {
      return Upstream.Reply.json(400, "{\"error\":\"invalid_request\"}");
    }
    return Upstream.Reply.json(200, "{\"access_token\":\"token-for-" + audience + "\"}");
  }

  private Upstream.Reply tokens(Login login, String refresh, String identity) {
    var access = claims(login).claim("realm_access", Map.of("roles", login.roles())).build();
    return Upstream.Reply.json(
        200,
        "{\"access_token\":\""
            + sign(access)
            + "\",\"refresh_token\":\""
            + refresh
            + "\",\"id_token\":\""
            + identity
            + "\",\"expires_in\":"
            + accessSeconds
            + "}");
  }

  private JWTClaimsSet.Builder claims(Login login) {
    Instant now = Instant.now();
    return new JWTClaimsSet.Builder()
        .issuer(issuer)
        .subject("subject-of-" + login.name())
        .issueTime(Date.from(now))
        .expirationTime(Date.from(now.plusSeconds(300)));
  }

  private String sign(JWTClaimsSet claims) {
    try {
      if (unsignedByUs) {
        // Signed with a key that anyone who knows the client secret would have.
        var forged = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        forged.sign(new MACSigner((SECRET + SECRET + SECRET).getBytes(StandardCharsets.UTF_8)));
        return forged.serialize();
      }
      var token =
          new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(), claims);
      token.sign(new RSASSASigner(key));
      return token.serialize();
    } catch (JOSEException failed) {
      throw new IllegalStateException(failed);
    }
  }

  private static Upstream.Reply invalidGrant() {
    return Upstream.Reply.json(400, "{\"error\":\"invalid_grant\"}");
  }

  private static String challenge(String verifier) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(Upstream.digest().digest(verifier.getBytes(StandardCharsets.US_ASCII)));
  }
}
