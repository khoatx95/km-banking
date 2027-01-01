package com.kbi.audit.adapter.out.kms;

import com.kbi.audit.application.port.out.SigningKey;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/** Signs and verifies with OpenBao Transit. The key never leaves it. */
public class OpenBaoSigningKey implements SigningKey {
  private final RestClient client;
  private final CircuitBreaker breaker;
  private final KeyServiceLogin login;

  /** Creates the open bao signing key from its collaborators. */
  public OpenBaoSigningKey(RestClient client, CircuitBreaker breaker, KeyServiceLogin login) {
    this.client = client;
    this.breaker = breaker;
    this.login = login;
  }

  @Override
  public String sign(String text) {
    return guarded(() -> {
      JsonNode answer =
          post("/v1/transit/sign/" + login.keyName(), token(), Map.of("input", encode(text)));
      return field(answer, "data", "signature").asString();
    });
  }

  @Override
  public boolean verify(String text, String signature) {
    if (!signature.startsWith("vault:v")) {
      return false;
    }
    return guarded(() -> {
      JsonNode answer =
          post(
              "/v1/transit/verify/" + login.keyName(),
              token(),
              Map.of("input", encode(text), "signature", signature));
      return field(answer, "data", "valid").asBoolean();
    });
  }

  private String token() {
    JsonNode answer =
        post(
            "/v1/auth/approle/login",
            null,
            Map.of("role_id", login.roleId(), "secret_id", login.secretId()));
    return field(answer, "auth", "client_token").asString();
  }

  private JsonNode post(String path, @Nullable String token, Map<String, String> body) {
    var request = client.post().uri(path);
    if (token != null) {
      request = request.header("X-Vault-Token", token);
    }
    JsonNode answer = request.body(body).retrieve().body(JsonNode.class);
    if (answer == null) {
      throw new KeyServiceException("the key service answered without a body");
    }
    return answer;
  }

  private <T> T guarded(Supplier<T> call) {
    try {
      return breaker.executeSupplier(call);
    } catch (CallNotPermittedException open) {
      throw new KeyServiceException("the key service is not being called after failures", open);
    } catch (RestClientException failed) {
      throw new KeyServiceException("the call to the key service failed", failed);
    }
  }

  private static JsonNode field(JsonNode answer, String object, String name) {
    JsonNode value = answer.path(object).path(name);
    if (value.isMissingNode() || value.isNull()) {
      throw new KeyServiceException("the key service answer has no " + object + "." + name);
    }
    return value;
  }

  private static String encode(String text) {
    return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
  }
}
