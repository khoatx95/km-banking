package com.kbi.gateway.adapter.in.web;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.web.util.UriUtils;

/**
 * The path of a request as the routed service will read it. A path that two readers could read in
 * two ways is refused before a route is chosen (SAD-004 Path check).
 */
final class RequestPath {
  private static final Pattern AMBIGUOUS =
      Pattern.compile("\\\\|;|//|%2f|%5c|%3b|%00|(^|/)(\\.|%2e){1,2}(/|;|$)");

  private RequestPath() {}

  /** The decoded path; empty when the path is refused. */
  static Optional<String> read(String raw) {
    if (AMBIGUOUS.matcher(raw.toLowerCase(Locale.ROOT)).find()) {
      return Optional.empty();
    }
    try {
      return Optional.of(UriUtils.decode(raw, StandardCharsets.UTF_8));
    } catch (IllegalArgumentException undecodable) {
      return Optional.empty();
    }
  }
}
