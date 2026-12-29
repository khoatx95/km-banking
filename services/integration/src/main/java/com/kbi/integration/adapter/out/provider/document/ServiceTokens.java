package com.kbi.integration.adapter.out.provider.document;

import com.kbi.integration.domain.Failure;
import com.kbi.integration.domain.ProviderFailureException;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The service's own token for calling another service: the client credentials grant, kept in memory
 * and renewed a minute before it expires (SAD-001 Tokens between services).
 */
public class ServiceTokens {
  private static final Duration RENEW_BEFORE = Duration.ofMinutes(1);

  private final HttpClient client;
  private final URI tokenUri;
  private final String form;
  private final JsonMapper json;
  private final Clock clock;
  private @Nullable String token;
  private Instant renewAt = Instant.EPOCH;

  /** Creates the token source of the client {@code integration}. */
  public ServiceTokens(
      HttpClient client,
      URI tokenUri,
      String clientId,
      String secret,
      JsonMapper json,
      Clock clock) {
    this.client = client;
    this.tokenUri = tokenUri;
    this.form =
        // The token is addressed to document alone: the client's audience is an optional scope.
        "grant_type=client_credentials&scope=aud-document&client_id="
            + URLEncoder.encode(clientId, StandardCharsets.UTF_8)
            + "&client_secret="
            + URLEncoder.encode(secret, StandardCharsets.UTF_8);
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
      throw new ProviderFailureException(Failure.NOT_CONNECTED);
    }
    renewAt = clock.instant().plusSeconds(answer.path("expires_in").asLong(0)).minus(RENEW_BEFORE);
    token = fresh;
    return fresh;
  }

  private JsonNode requested() {
    var request =
        HttpRequest.newBuilder(tokenUri)
            .timeout(Duration.ofSeconds(3))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build();
    try {
      HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
      if (response.statusCode() != 200) {
        throw new ProviderFailureException(Failure.NOT_CONNECTED);
      }
      return json.readTree(response.body());
    } catch (IOException unreachable) {
      throw new ProviderFailureException(Failure.NOT_CONNECTED, unreachable);
    } catch (InterruptedException stopped) {
      Thread.currentThread().interrupt();
      throw new ProviderFailureException(Failure.TIMEOUT, stopped);
    }
  }
}
