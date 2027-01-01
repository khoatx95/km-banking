package com.kbi.bff.adapter.out.client;

import com.kbi.bff.domain.Refusal;
import com.kbi.bff.domain.RefusedException;
import com.kbi.bff.domain.Step;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** An answer of an owner that is no success: its status and listed reason, never its words. */
final class OwnerRefusals {
  private static final Map<Integer, Refusal> STATUSES =
      Map.of(
          400, Refusal.INVALID,
          401, Refusal.UNAUTHENTICATED,
          403, Refusal.FORBIDDEN,
          404, Refusal.UNKNOWN,
          409, Refusal.CONFLICT,
          410, Refusal.GONE,
          413, Refusal.TOO_LARGE,
          415, Refusal.UNSUPPORTED,
          422, Refusal.UNPROCESSABLE,
          429, Refusal.TOO_MANY);
  private static final Set<Refusal> OF_A_TOKEN = Set.of(Refusal.UNAUTHENTICATED, Refusal.FORBIDDEN);
  private static final Pattern SECONDS = Pattern.compile("[0-9]{1,6}");

  private final JsonMapper json;

  OwnerRefusals(JsonMapper json) {
    this.json = json;
  }

  RefusedException of(int status, HttpHeaders headers, byte[] body, Step.Proof proof) {
    Refusal refusal = STATUSES.getOrDefault(status, Refusal.UNAVAILABLE);
    // A refused token of bff itself is a fault of the platform, not of the app.
    if (proof == Step.Proof.SERVICE && OF_A_TOKEN.contains(refusal)) {
      refusal = Refusal.UNAVAILABLE;
    }
    String reason = refusal == Refusal.UNAVAILABLE ? refusal.name() : reason(body);
    return RefusedException.ofOwner(refusal, reason, retryAfter(headers));
  }

  private @Nullable String reason(byte[] body) {
    try {
      JsonNode reason = json.readTree(body).path("reason");
      return reason.isString() ? reason.asString() : null;
    } catch (JacksonException unreadable) {
      return null;
    }
  }

  private static OptionalLong retryAfter(HttpHeaders headers) {
    List<String> values = headers.getOrEmpty(HttpHeaders.RETRY_AFTER);
    return values.size() == 1 && SECONDS.matcher(values.get(0)).matches()
        ? OptionalLong.of(Long.parseLong(values.get(0)))
        : OptionalLong.empty();
  }
}
