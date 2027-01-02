package com.kbi.notification;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * The record of integration for operations that are not safe to repeat: it performs each reference
 * once and answers a failed one with the stored outcome, also after the provider came back
 * (SAD-002).
 */
final class Once {
  private static final Pattern REFERENCE = Pattern.compile("\"reference\":\"([^\"]+)\"");

  private static final Pattern NOT_REPEATABLE =
      Pattern.compile("/v1/(telco/sms|email/messages|e-signature/signings)");

  private final Map<String, Integer> outcomes = new ConcurrentHashMap<>();

  /** A stored answer. */
  record Stored(int status, String body) {}

  /** The stored failure of the reference; the first request only leaves its status. */
  Optional<Stored> earlier(String path, String body, int status) {
    var reference = REFERENCE.matcher(body);
    if (!NOT_REPEATABLE.matcher(path).find() || !reference.find()) {
      return Optional.empty();
    }
    Integer before = outcomes.putIfAbsent(path + reference.group(1), status);
    if (before == null || before == 200) {
      return Optional.empty();
    }
    String outcome = before == 503 ? "UNAVAILABLE" : "OUTCOME_UNKNOWN";
    return Optional.of(
        new Stored(before, "{\"outcome\":\"" + outcome + "\",\"reasonCodes\":[\"repeated\"]}"));
  }
}
