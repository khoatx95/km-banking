package com.kbi.standin;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.NullMarked;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * The record that integration keeps of the operations that are not safe to repeat, for the
 * stand-ins of the services that call them (SAD-002): it performs each reference once and answers a
 * failed one with the stored outcome, also after the provider came back. The operations are those
 * that the published contract of integration marks {@code x-idempotency: natural-key}, so the
 * stand-in cannot drift from it. Tests run in the directory of their service.
 */
@NullMarked
public final class IntegrationRecord {
  private static final Path CONTRACT = Path.of("..", "integration", "api", "openapi.yaml");
  private static final Pattern REFERENCE = Pattern.compile("\"reference\"\\s*:\\s*\"([^\"]+)\"");

  private final Set<String> oneShot = operations();
  private final Map<String, Integer> failures = new ConcurrentHashMap<>();

  /** A stored answer. */
  public record Stored(int status, String body) {}

  /**
   * The stored failure of the reference in the body, when an earlier request under it failed.
   *
   * @param path the path of the request
   * @param body its body
   */
  public Optional<Stored> earlier(String path, String body) {
    return key(path, body)
        .flatMap(key -> Optional.ofNullable(failures.get(key)))
        .map(status ->
            new Stored(
                status,
                "{\"outcome\":\""
                    + (status == 503 ? "UNAVAILABLE" : "OUTCOME_UNKNOWN")
                    + "\",\"reasonCodes\":[\"repeated\"]}"));
  }

  /**
   * Keeps the status that the first request under a reference got, when it was a failure.
   *
   * @param path the path of the request
   * @param body its body
   * @param status what it was answered with
   */
  public void record(String path, String body, int status) {
    if (status != 200) {
      key(path, body).ifPresent(key -> failures.putIfAbsent(key, status));
    }
  }

  private Optional<String> key(String path, String body) {
    var reference = REFERENCE.matcher(body);
    return oneShot.contains(path) && reference.find()
        ? Optional.of(path + " " + reference.group(1))
        : Optional.empty();
  }

  private static Set<String> operations() {
    try (Reader contract = Files.newBufferedReader(CONTRACT, StandardCharsets.UTF_8)) {
      Map<?, ?> document = new Yaml(new SafeConstructor(new LoaderOptions())).load(contract);
      Set<String> found =
          ((Map<?, ?>) Objects.requireNonNull(document.get("paths"), "no paths"))
              .entrySet().stream()
                  .filter(path -> isOneShot((Map<?, ?>) path.getValue()))
                  .map(path -> String.valueOf(path.getKey()))
                  .collect(Collectors.toUnmodifiableSet());
      if (found.isEmpty()) {
        throw new IllegalStateException(CONTRACT + " marks no operation as natural-key");
      }
      return found;
    } catch (IOException unreadable) {
      throw new UncheckedIOException(unreadable);
    }
  }

  private static boolean isOneShot(Map<?, ?> path) {
    return path.get("post") instanceof Map<?, ?> post
        && "natural-key".equals(post.get("x-idempotency"));
  }
}
