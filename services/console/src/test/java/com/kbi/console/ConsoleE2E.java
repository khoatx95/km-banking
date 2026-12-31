package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.Test;

/**
 * Staff sign in to the deployed console through the realm's own pages, and the reviewer's pages
 * call the real review with a token exchanged for them (PRD-004 FR-013 to FR-015).
 * scripts/test-deployed.py starts the stack and creates the people.
 */
class ConsoleE2E {
  private static final String BASE = setting("CONSOLE_E2E_BASE_URL");
  private static final HttpClient CLIENT = client();

  @Test
  void reviewerSignsInWithBothFactorsSeesTheQueueAndSignsOut() {
    Browser reviewer = new Browser();
    var home = reviewer.signIn("REVIEWER", "2");

    assertThat(home.statusCode()).isEqualTo(200);
    assertThat(home.body()).contains("Cases that wait for review").doesNotContain("Applications");
    var queue = reviewer.get(BASE + "/console/cases");
    assertThat(queue.statusCode()).isEqualTo(200);
    assertThat(queue.body()).contains("No case waits.");

    var signedOut =
        reviewer.submit(BASE + "/console/sign-out", Map.of("_csrf", csrf(queue.body())));

    assertThat(signedOut.statusCode()).isEqualTo(303);
    assertThat(reviewer.get(BASE + "/console/cases").statusCode()).isEqualTo(303);
  }

  @Test
  void anAuditorReachesNoReviewPage() {
    Browser auditor = new Browser();

    assertThat(auditor.signIn("AUDITOR", "2").statusCode()).isEqualTo(200);
    assertThat(auditor.get(BASE + "/console/cases").statusCode()).isEqualTo(403);
    assertThat(auditor.get(BASE + "/console/applications").statusCode()).isEqualTo(403);
  }

  @Test
  void requestForThePasswordAloneGivesNoSession() {
    Browser reviewer = new Browser();

    var answer = reviewer.signIn("REVIEWER", "1");

    assertThat(answer.statusCode()).isEqualTo(403);
    assertThat(reviewer.get(BASE + "/console").statusCode()).isEqualTo(303);
  }

  /** A browser of one person: it keeps the cookies of each host and follows no redirect. */
  private static final class Browser {
    private final Map<String, Map<String, String>> cookies = new LinkedHashMap<>();

    HttpResponse<String> get(String address) {
      return send(address, HttpRequest.newBuilder(URI.create(address)).GET());
    }

    HttpResponse<String> submit(String address, Map<String, String> form) {
      return send(
          address,
          HttpRequest.newBuilder(URI.create(address))
              .header("Content-Type", "application/x-www-form-urlencoded")
              .POST(HttpRequest.BodyPublishers.ofString(encoded(form))));
    }

    /**
     * Signs in as the person, with the level that the request asks for, and returns the page where
     * the console leaves the browser.
     */
    HttpResponse<String> signIn(String person, String level) {
      var toRealm = get(BASE + "/console/sign-in");
      assertThat(toRealm.statusCode()).isEqualTo(302);
      var page = get(location(toRealm).replace("acr_values=2", "acr_values=" + level));
      for (int step = 0; step < 6; step++) {
        if (page.statusCode() == 302 || page.statusCode() == 303) {
          String next = location(page);
          if (next.startsWith(BASE + "/console/callback")) {
            var callback = get(next);
            return callback.statusCode() == 303 ? get(BASE + "/console") : callback;
          }
          page = get(next);
          continue;
        }
        String action = found(Pattern.compile("<form[^>]*action=\"([^\"]+)\""), page.body());
        Map<String, String> form =
            page.body().contains("name=\"password\"")
                ? Map.of(
                    "username",
                    "e2e-" + person.toLowerCase(java.util.Locale.ROOT),
                    "password",
                    setting("CONSOLE_E2E_" + person + "_PASSWORD"))
                : Map.of("otp", code(setting("CONSOLE_E2E_" + person + "_TOTP")));
        page = submit(action.replace("&amp;", "&"), form);
      }
      throw new AssertionError("the sign-in did not end: " + page.body());
    }

    private HttpResponse<String> send(String address, HttpRequest.Builder request) {
      String host = URI.create(address).getAuthority();
      Map<String, String> held = cookies.computeIfAbsent(host, name -> new LinkedHashMap<>());
      if (!held.isEmpty()) {
        request.header(
            "Cookie",
            held.entrySet().stream()
                .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                .collect(Collectors.joining("; ")));
      }
      try {
        var response =
            CLIENT.send(
                request.header("Accept", "text/html").build(),
                HttpResponse.BodyHandlers.ofString());
        for (String cookie : response.headers().allValues("Set-Cookie")) {
          String[] pair = cookie.split(";", 2)[0].split("=", 2);
          if (pair.length < 2 || pair[1].isEmpty()) {
            held.remove(pair[0]);
          } else {
            held.put(pair[0], pair[1]);
          }
        }
        return response;
      } catch (IOException failed) {
        throw new UncheckedIOException(failed);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(interrupted);
      }
    }
  }

  private static String location(HttpResponse<String> response) {
    return response
        .uri()
        .resolve(response.headers().firstValue("Location").orElseThrow())
        .toString();
  }

  private static String csrf(String page) {
    return found(Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\""), page);
  }

  private static String found(Pattern pattern, String text) {
    Matcher matcher = pattern.matcher(text);
    assertThat(matcher.find()).as("%s in %s", pattern, text).isTrue();
    return Objects.requireNonNull(matcher.group(1));
  }

  private static String encoded(Map<String, String> form) {
    return form.entrySet().stream()
        .map(field ->
            field.getKey() + "=" + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8))
        .collect(Collectors.joining("&"));
  }

  // The time-based code of RFC 6238, six digits for a period of 30 seconds.
  private static String code(String secret) {
    try {
      Mac mac = Mac.getInstance("HmacSHA1");
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
      byte[] hash =
          mac.doFinal(ByteBuffer.allocate(8).putLong(Instant.now().getEpochSecond() / 30).array());
      int offset = hash[hash.length - 1] & 15;
      int value = ByteBuffer.wrap(hash, offset, 4).getInt() & 0x7fffffff;
      return String.format(java.util.Locale.ROOT, "%06d", value % 1_000_000);
    } catch (GeneralSecurityException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  private static String setting(String name) {
    return Objects.requireNonNull(System.getenv(name), name + " is not set");
  }

  private static HttpClient client() {
    try (InputStream authority = Files.newInputStream(Path.of(setting("CONSOLE_E2E_CA")))) {
      KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
      store.load(null, null);
      store.setCertificateEntry(
          "authority", CertificateFactory.getInstance("X.509").generateCertificate(authority));
      var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      trust.init(store);
      var context = SSLContext.getInstance("TLS");
      context.init(null, trust.getTrustManagers(), null);
      return HttpClient.newBuilder().sslContext(context).proxy(HttpClient.Builder.NO_PROXY).build();
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (GeneralSecurityException failed) {
      throw new IllegalStateException(failed);
    }
  }
}
