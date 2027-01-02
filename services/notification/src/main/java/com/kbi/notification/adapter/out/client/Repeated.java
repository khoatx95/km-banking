package com.kbi.notification.adapter.out.client;

import java.util.stream.StreamSupport;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tells that integration answered from its record: the provider did not get the message under this
 * reference and never will, so a new attempt needs a new one (SAD-002 Capabilities).
 */
final class Repeated {
  private static final JsonMapper JSON = JsonMapper.shared();

  private Repeated() {}

  /** Whether the answer is the stored outcome that the provider could not be used. */
  static boolean unavailable(int status, Object body) {
    if (status != 503 || !(body instanceof String problem)) {
      return false;
    }
    try {
      var answer = JSON.readTree(problem);
      return answer.path("outcome").asString("").equals("UNAVAILABLE")
          && StreamSupport.stream(answer.path("reasonCodes").spliterator(), false)
              .anyMatch(code -> code.asString("").equals("repeated"));
    } catch (JacksonException unreadable) {
      return false;
    }
  }
}
