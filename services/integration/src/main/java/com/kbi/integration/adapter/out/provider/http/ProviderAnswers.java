package com.kbi.integration.adapter.out.provider.http;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Failure;
import com.kbi.integration.domain.ProviderFailureException;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Translates the response of a provider into an answer or a failure. Its text stays here. */
final class ProviderAnswers {
  private static final Map<Integer, Failure> FAILURES =
      Map.of(
          401, Failure.REFUSED_CREDENTIAL,
          400, Failure.REJECTED,
          404, Failure.REJECTED,
          409, Failure.REJECTED,
          413, Failure.REJECTED,
          422, Failure.REJECTED,
          429, Failure.THROTTLED,
          502, Failure.GATEWAY,
          503, Failure.SERVICE_UNAVAILABLE,
          504, Failure.GATEWAY);

  private final JsonMapper json;

  ProviderAnswers(JsonMapper json) {
    this.json = json;
  }

  <T> Answer<T> read(HttpResponse<byte[]> response, Class<T> type) {
    int status = response.statusCode();
    if (status != 200) {
      throw new ProviderFailureException(failure(status), retryAfter(response));
    }
    try {
      JsonNode answer = json.readTree(response.body());
      boolean declined = declined(answer);
      JsonNode reference = answer.path("providerReference");
      return new Answer<>(
          declined,
          reference.isString() ? reference.asString() : null,
          declined ? null : result(answer.path("result"), type),
          codes(answer));
    } catch (JacksonException | IllegalArgumentException broken) {
      throw new ProviderFailureException(Failure.CONTRACT_BROKEN, broken);
    }
  }

  private static boolean declined(JsonNode answer) {
    String state = answer.path("status").asString("");
    if (!state.equals("OK") && !state.equals("DECLINED")) {
      throw new ProviderFailureException(Failure.CONTRACT_BROKEN);
    }
    return state.equals("DECLINED");
  }

  private <T> @Nullable T result(JsonNode result, Class<T> type) {
    if (type == Void.class) {
      return null;
    }
    if (result.isMissingNode() || result.isNull()) {
      throw new ProviderFailureException(Failure.CONTRACT_BROKEN);
    }
    return json.readerFor(type)
        .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .with(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
        .readValue(result);
  }

  private static List<String> codes(JsonNode answer) {
    List<String> codes = new ArrayList<>();
    answer
        .path("reasonCodes")
        .forEach(code -> {
          if (code.asString("").matches("[a-z0-9-]{1,60}")) {
            codes.add(code.asString());
          }
        });
    return codes;
  }

  private static Failure failure(int status) {
    Failure known = FAILURES.get(status);
    if (known != null) {
      return known;
    }
    return status >= 500 ? Failure.SERVER_ERROR : Failure.CONTRACT_BROKEN;
  }

  private static @Nullable Duration retryAfter(HttpResponse<?> response) {
    return response
        .headers()
        .firstValue("Retry-After")
        .filter(value -> value.matches("[0-9]{1,6}"))
        .map(value -> Duration.ofSeconds(Long.parseLong(value)))
        .orElse(null);
  }
}
