package com.kbi.console;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.yaml.snakeyaml.Yaml;

/** The documented responses of the pages. */
final class Contracts {
  private static final Map<String, Object> API = api();

  private Contracts() {}

  /** What the response has that the contract does not document for the operation. */
  static List<String> problems(String method, String path, HttpResponse<String> response) {
    Map<String, Object> operation =
        object(object(object(API, "paths"), path), method.toLowerCase(Locale.ROOT));
    Object documented = object(operation, "responses").get(String.valueOf(response.statusCode()));
    if (documented == null) {
      return List.of("status " + response.statusCode() + " is not documented for " + path);
    }
    Map<String, Object> answer = object(documented);
    if (answer.get("$ref") instanceof String reference) {
      String name = reference.substring(reference.lastIndexOf('/') + 1);
      answer = object(object(object(API, "components"), "responses"), name);
    }
    List<String> found = new ArrayList<>();
    String type = response.headers().firstValue("Content-Type").orElse("");
    if (answer.get("content") != null
        && object(answer, "content").keySet().stream().noneMatch(type::startsWith)) {
      found.add("the type " + type + " is not documented for " + path);
    }
    if (answer.get("headers") != null) {
      for (String header : object(answer, "headers").keySet()) {
        if (response.headers().firstValue(header).isEmpty()) {
          found.add("the header " + header + " is missing for " + path);
        }
      }
    }
    return found;
  }

  private static Map<String, Object> object(Map<String, Object> parent, String name) {
    return object(Objects.requireNonNull(parent.get(name), name));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> object(Object value) {
    return (Map<String, Object>) value;
  }

  private static Map<String, Object> api() {
    try {
      return new Yaml().load(Files.readString(Path.of("api/openapi.yaml")));
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    }
  }
}
