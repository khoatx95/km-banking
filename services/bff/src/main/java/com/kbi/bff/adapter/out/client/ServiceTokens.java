package com.kbi.bff.adapter.out.client;

import com.kbi.bff.domain.Refusal;
import com.kbi.bff.domain.RefusedException;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The token of bff for one called service, used only before the app has a step token: the client
 * credentials grant with the scope of that audience, kept in memory and renewed a minute before it
 * expires (SAD-001 Tokens between services).
 */
public class ServiceTokens {
  private static final Duration RENEW_BEFORE = Duration.ofMinutes(1);

  private final Grant grant;
  private final HttpClient client;
  private final JsonMapper json;
  private final Clock clock;
  private @Nullable String token;
  private Instant renewAt = Instant.EPOCH;

  /**
   * How the service proves who it is.
   *
   * @param tokenUri the token endpoint
   * @param clientId the client of this service
   * @param secret its secret
   * @param audience the called service
   */
  public record Grant(URI tokenUri, String clientId, String secret, String audience) {
    /** Never prints the secret. */
    @Override
    public String toString() {
      return "Grant[clientId=" + clientId + ", audience=" + audience + "]";
    }

    String form() {
      return "grant_type=client_credentials&client_id="
          + URLEncoder.encode(clientId, StandardCharsets.UTF_8)
          + "&client_secret="
          + URLEncoder.encode(secret, StandardCharsets.UTF_8)
          + "&scope="
          + URLEncoder.encode("aud-" + audience, StandardCharsets.UTF_8);
    }
  }

  /** Creates the token source. */
  public ServiceTokens(Grant grant, HttpClient client, JsonMapper json, Clock clock) {
    this.grant = grant;
    this.client = client;
    this.json = json;
    this.clock = clock;
  }

  /** A token that is valid for at least a minute. */
  synchronized String token() {
    String current = token;
    if (current != null && clock.instant().isBefore(renewAt)) {
      return current;
    }
    JsonNode answer = requested();
    String fresh = answer.path("access_token").asString("");
    if (fresh.isEmpty()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    renewAt = clock.instant().plusSeconds(answer.path("expires_in").asLong(0)).minus(RENEW_BEFORE);
    token = fresh;
    return fresh;
  }

  private JsonNode requested() {
    var request =
        HttpRequest.newBuilder(grant.tokenUri())
            .timeout(Duration.ofSeconds(3))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(grant.form()))
            .build();
    try {
      HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
      if (response.statusCode() != 200) {
        throw new RefusedException(Refusal.UNAVAILABLE);
      }
      return json.readTree(response.body());
    } catch (IOException | JacksonException unreachable) {
      throw new RefusedException(Refusal.UNAVAILABLE, unreachable);
    } catch (InterruptedException stopped) {
      Thread.currentThread().interrupt();
      throw new RefusedException(Refusal.UNAVAILABLE, stopped);
    }
  }
}
