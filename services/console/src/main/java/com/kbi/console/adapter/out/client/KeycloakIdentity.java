package com.kbi.console.adapter.out.client;

import com.kbi.console.application.model.SignInRequest;
import com.kbi.console.application.model.SignedIn;
import com.kbi.console.application.model.Tokens;
import com.kbi.console.application.port.out.IdentityProvider;
import com.kbi.console.domain.Person;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import com.kbi.console.domain.Role;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sign-in and tokens at Keycloak: authorization code with PKCE, a second factor as a level of
 * authentication, and one token with one audience for each called service.
 */
public class KeycloakIdentity implements IdentityProvider {
  private static final Logger LOG = LoggerFactory.getLogger(KeycloakIdentity.class);
  private static final String SECOND_FACTOR_LEVEL = "2";
  private static final String EXCHANGED_TYPE = "urn:ietf:params:oauth:token-type:access_token";

  private final Client client;
  private final Calls calls;
  private final Readers readers;
  private final JsonMapper json;
  private final Clock clock;

  /**
   * Who the console is for Keycloak.
   *
   * @param authorizationUri where the browser signs in
   * @param tokenUri where the console gets tokens
   * @param logoutUri where the console ends a session
   * @param redirectUri where Keycloak sends the browser back
   * @param clientId the client of the console
   * @param secret its secret
   */
  public record Client(
      URI authorizationUri,
      URI tokenUri,
      URI logoutUri,
      URI redirectUri,
      String clientId,
      String secret) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Client[clientId=" + clientId + "]";
    }
  }

  /**
   * What the two tokens of a sign-in say, each read only after its signature, issuer, audience and
   * time are checked; a token that fails a check refuses the sign-in.
   *
   * @param identity reads the ID token
   * @param roles reads the realm roles of the access token
   */
  public record Readers(
      Function<String, IdentityClaims> identity, Function<String, List<String>> roles) {}

  /** Creates the adapter. */
  public KeycloakIdentity(
      Client client, Calls calls, Readers readers, JsonMapper json, Clock clock) {
    this.client = client;
    this.calls = calls;
    this.readers = readers;
    this.json = json;
    this.clock = clock;
  }

  @Override
  public URI signInAddress(String state, SignInRequest request) {
    Map<String, String> query = new LinkedHashMap<>();
    query.put("response_type", "code");
    query.put("client_id", client.clientId());
    query.put("redirect_uri", client.redirectUri().toString());
    query.put("scope", "openid");
    query.put("state", state);
    query.put("nonce", request.nonce());
    query.put("code_challenge", Pkce.challenge(request.verifier()));
    query.put("code_challenge_method", "S256");
    // A new authentication each time, not the single sign-on session of Keycloak.
    query.put("prompt", "login");
    query.put("max_age", "0");
    query.put("acr_values", SECOND_FACTOR_LEVEL);
    return URI.create(client.authorizationUri() + "?" + Calls.encoded(query));
  }

  @Override
  public SignedIn redeem(String code, SignInRequest request) {
    Answer response =
        post(
            client.tokenUri(),
            Map.of(
                "grant_type",
                "authorization_code",
                "code",
                code,
                "redirect_uri",
                client.redirectUri().toString(),
                "code_verifier",
                request.verifier()));
    if (response.status() != 200) {
      throw new RefusedException(refused(response, Refusal.SIGN_IN));
    }
    JsonNode answer = read(response);
    IdentityClaims identity = readers.identity().apply(answer.path("id_token").asString(""));
    if (!request.nonce().equals(identity.nonce())) {
      throw new RefusedException(Refusal.SIGN_IN);
    }
    Tokens tokens = tokens(answer);
    var person =
        new Person(
            identity.subject(), identity.name(), Role.of(readers.roles().apply(tokens.access())));
    boolean secondFactor = SECOND_FACTOR_LEVEL.equals(identity.level());
    return new SignedIn(person, secondFactor, identity.authenticatedAt(), tokens);
  }

  @Override
  public Tokens renew(Tokens held) {
    Answer response =
        post(
            client.tokenUri(),
            Map.of("grant_type", "refresh_token", "refresh_token", held.refresh()));
    if (response.status() != 200) {
      // Keycloak has ended the session.
      throw new RefusedException(refused(response, Refusal.NO_SESSION));
    }
    return tokens(read(response));
  }

  @Override
  public String tokenFor(Tokens held, String audience) {
    Answer response =
        post(
            client.tokenUri(),
            Map.of(
                "grant_type",
                "urn:ietf:params:oauth:grant-type:token-exchange",
                "subject_token",
                held.access(),
                "subject_token_type",
                EXCHANGED_TYPE,
                "requested_token_type",
                EXCHANGED_TYPE,
                "scope",
                "aud-" + audience,
                "audience",
                audience));
    if (response.status() != 200) {
      throw new RefusedException(refused(response, Refusal.UNAVAILABLE));
    }
    String token = read(response).path("access_token").asString("");
    if (token.isEmpty()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return token;
  }

  @Override
  public void end(Tokens held) {
    try {
      Answer response = post(client.logoutUri(), Map.of("refresh_token", held.refresh()));
      if (response.status() >= 300) {
        LOG.warn("Keycloak did not end a session: status {}", response.status());
      }
    } catch (RefusedException unreachable) {
      // The session of the console is gone either way; the one of Keycloak ends by its own limit.
      LOG.warn("Keycloak was not reached to end a session");
    }
  }

  private Answer post(URI address, Map<String, String> values) {
    Map<String, String> form = new LinkedHashMap<>(values);
    form.put("client_id", client.clientId());
    form.put("client_secret", client.secret());
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
    return calls.send(
        HttpMethod.POST, address, headers, Calls.encoded(form).getBytes(StandardCharsets.UTF_8));
  }

  // A refused grant is about this session or code; anything else is a fault of the setup or of
  // Keycloak, which a new sign-in would not mend.
  private Refusal refused(Answer response, Refusal grantRefusal) {
    boolean refusedGrant =
        response.status() == 400
            && "invalid_grant".equals(read(response).path("error").asString(""));
    if (!refusedGrant) {
      LOG.warn("Keycloak refused a request: status {}", response.status());
    }
    return refusedGrant ? grantRefusal : Refusal.UNAVAILABLE;
  }

  private JsonNode read(Answer response) {
    try {
      return json.readTree(response.body());
    } catch (tools.jackson.core.JacksonException unreadable) {
      throw new RefusedException(Refusal.UNAVAILABLE, unreadable);
    }
  }

  private Tokens tokens(JsonNode answer) {
    String access = answer.path("access_token").asString("");
    String refresh = answer.path("refresh_token").asString("");
    if (access.isEmpty() || refresh.isEmpty()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return new Tokens(
        access, refresh, clock.instant().plusSeconds(answer.path("expires_in").asLong(0)));
  }
}
