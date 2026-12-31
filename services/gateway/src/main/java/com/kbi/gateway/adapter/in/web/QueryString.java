package com.kbi.gateway.adapter.in.web;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** The parameters of a query, in the form encoding that the servlet container reads. */
final class QueryString {
  private QueryString() {}

  /** Whether every part of the query can be decoded. */
  static boolean readable(@Nullable String query) {
    return read(query).isPresent();
  }

  /** The parameters; none when the query cannot be read, which the guard refuses. */
  static Map<String, String[]> parameters(@Nullable String query) {
    return read(query).orElse(Map.of());
  }

  private static Optional<Map<String, String[]>> read(@Nullable String query) {
    Map<String, List<String>> found = new LinkedHashMap<>();
    try {
      for (String part : query == null ? new String[0] : query.split("&")) {
        if (part.isEmpty()) {
          continue;
        }
        int equals = part.indexOf('=');
        String name = equals < 0 ? part : part.substring(0, equals);
        String value = equals < 0 ? "" : part.substring(equals + 1);
        found.computeIfAbsent(decode(name), key -> new ArrayList<>()).add(decode(value));
      }
    } catch (IllegalArgumentException undecodable) {
      return Optional.empty();
    }
    Map<String, String[]> parameters = new LinkedHashMap<>();
    found.forEach((name, values) -> parameters.put(name, values.toArray(String[]::new)));
    return Optional.of(Collections.unmodifiableMap(parameters));
  }

  private static String decode(String encoded) {
    return URLDecoder.decode(encoded, StandardCharsets.UTF_8);
  }
}
