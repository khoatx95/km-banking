package com.kbi.document.adapter.out.kms;

import com.kbi.document.application.model.DataKey;
import com.kbi.document.application.port.out.KeyService;
import com.kbi.document.domain.Refusal;
import com.kbi.document.domain.RefusedException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.util.Base64;
import java.util.Map;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * Data keys from the transit engine of OpenBao: it wraps them with a key that never leaves it
 * (DEC-017 Q2).
 */
public class OpenBaoKeyService implements KeyService {
  private final RestClient client;
  private final CircuitBreaker breaker;
  private final KeyServiceLogin login;

  /** Creates the key service from its collaborators. */
  public OpenBaoKeyService(RestClient client, CircuitBreaker breaker, KeyServiceLogin login) {
    this.client = client;
    this.breaker = breaker;
    this.login = login;
  }

  @Override
  public DataKey newKey() {
    return guarded(() -> {
      JsonNode answer =
          post("/v1/transit/datakey/plaintext/" + login.keyName(), token(), Map.of("bits", "256"));
      return new DataKey(
          Base64.getDecoder().decode(text(answer, "data", "plaintext")),
          text(answer, "data", "ciphertext"));
    });
  }

  @Override
  public byte[] unwrap(String wrapped) {
    return guarded(() -> {
      JsonNode answer =
          post("/v1/transit/decrypt/" + login.keyName(), token(), Map.of("ciphertext", wrapped));
      return Base64.getDecoder().decode(text(answer, "data", "plaintext"));
    });
  }

  private String token() {
    JsonNode answer =
        post(
            "/v1/auth/approle/login",
            null,
            Map.of("role_id", login.roleId(), "secret_id", login.secretId()));
    return text(answer, "auth", "client_token");
  }

  private JsonNode post(String path, @Nullable String token, Map<String, String> body) {
    var request = client.post().uri(path);
    if (token != null) {
      request = request.header("X-Vault-Token", token);
    }
    JsonNode answer = request.body(body).retrieve().body(JsonNode.class);
    if (answer == null) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return answer;
  }

  private static String text(JsonNode answer, String parent, String field) {
    String value = answer.path(parent).path(field).asString("");
    if (value.isEmpty()) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return value;
  }

  private <T> T guarded(Supplier<T> call) {
    try {
      return breaker.executeSupplier(call);
    } catch (RestClientException | CallNotPermittedException failed) {
      throw new RefusedException(Refusal.UNAVAILABLE, failed);
    }
  }
}
