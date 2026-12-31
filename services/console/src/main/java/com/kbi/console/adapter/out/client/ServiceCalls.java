package com.kbi.console.adapter.out.client;

import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import java.net.URI;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** The calls of a person to one service, each with their token for that service. */
public class ServiceCalls {
  private static final Map<Integer, Refusal> REFUSALS =
      Map.of(
          400, Refusal.INVALID,
          403, Refusal.FORBIDDEN,
          404, Refusal.UNKNOWN,
          409, Refusal.CONFLICT,
          422, Refusal.INVALID);

  private final URI base;
  private final Calls calls;
  private final JsonMapper json;

  /** Creates the calls of the service at the address. */
  public ServiceCalls(URI base, Calls calls, JsonMapper json) {
    this.base = base;
    this.calls = calls;
    this.json = json;
  }

  /** Reads and returns the answer. */
  <T> T get(String token, String path, Class<T> type) {
    return read(send(HttpMethod.GET, token, path, null), type);
  }

  /** Posts and returns the answer. */
  <T> T post(String token, String path, @Nullable Object body, Class<T> type) {
    return read(send(HttpMethod.POST, token, path, body), type);
  }

  /** Posts; the answer says nothing that the console shows. */
  void post(String token, String path, @Nullable Object body) {
    send(HttpMethod.POST, token, path, body);
  }

  /** Puts; the answer says nothing that the console shows. */
  void put(String token, String path, Object body) {
    send(HttpMethod.PUT, token, path, body);
  }

  /** Deletes. */
  void delete(String token, String path) {
    send(HttpMethod.DELETE, token, path, null);
  }

  /** Posts and returns the content with its type. */
  Answer content(String token, String path) {
    return send(HttpMethod.POST, token, path, null);
  }

  private Answer send(HttpMethod method, String token, String path, @Nullable Object body) {
    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(token);
    byte[] bytes = null;
    if (body != null) {
      headers.setContentType(MediaType.APPLICATION_JSON);
      bytes = json.writeValueAsBytes(body);
    }
    Answer answer = calls.send(method, base.resolve(path), headers, bytes);
    if (!answer.success()) {
      // The text of another service is not shown; the status says enough.
      throw new RefusedException(REFUSALS.getOrDefault(answer.status(), Refusal.UNAVAILABLE));
    }
    return answer;
  }

  private <T> T read(Answer answer, Class<T> type) {
    try {
      return json.readValue(answer.body(), type);
    } catch (JacksonException unreadable) {
      throw new RefusedException(Refusal.UNAVAILABLE, unreadable);
    }
  }
}
