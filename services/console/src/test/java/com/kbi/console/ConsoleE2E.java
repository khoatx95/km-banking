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
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.Test;

/**
 * Staff sign in to the deployed console through the realm's own pages, and the pages call the real
 * review, audit and screening with tokens exchanged for them (PRD-004 FR-013 to FR-015, FR-020 to
 * FR-024). scripts/test-deployed.py starts the stack and creates the people.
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

  // One sign-in for each person: Keycloak takes a time-based code only once.
  @Test
  void twoCompliancePeopleHoldAndBlockAndTheAuditorFindsTheHold() {
    final String application = UUID.randomUUID().toString();
    Browser first = new Browser();
    Browser second = new Browser();
    assertThat(first.signIn("COMPLIANCE", "2").statusCode()).isEqualTo(200);
    assertThat(second.signIn("COMPLIANCE_TWO", "2").statusCode()).isEqualTo(200);

    var asked =
        first.submit(
            BASE + "/console/holds",
            Map.of(
                "_csrf",
                csrf(first.get(BASE + "/console/holds").body()),
                "applicationId",
                application,
                "change",
                "PLACE",
                "reasonCode",
                "COURT_ORDER",
                "caseReference",
                "CASE-E2E-1"));

    assertThat(asked.statusCode()).as(asked.body()).isEqualTo(303);
    var waiting = second.get(BASE + "/console/holds");
    var confirmed =
        second.submit(
            BASE
                + found(
                    Pattern.compile("action=\"(/console/holds/[0-9a-f-]{36}/confirmation)\""),
                    waiting.body()),
            Map.of("_csrf", csrf(waiting.body())));
    assertThat(confirmed.statusCode()).as(confirmed.body()).isEqualTo(303);

    blocklistTakesEffect(first, second);

    Browser auditor = new Browser();
    assertThat(auditor.signIn("AUDITOR", "2").statusCode()).isEqualTo(200);
    var entries = auditor.get(BASE + "/console/audit?applicationId=" + application);
    assertThat(entries.statusCode()).isEqualTo(200);
    assertThat(entries.body()).contains(application).doesNotContain("No entry matches.");
    assertThat(auditor.get(BASE + "/console/cases").statusCode()).isEqualTo(403);
    assertThat(auditor.get(BASE + "/console/blocklist").statusCode()).isEqualTo(403);
  }

  private static void blocklistTakesEffect(Browser proposer, Browser approver) {
    String form = proposer.get(BASE + "/console/blocklist").body();
    var proposed =
        proposer.upload(
            BASE + "/console/blocklist",
            Map.of(
                "_csrf",
                csrf(form),
                "importId",
                found(Pattern.compile("name=\"importId\" value=\"([^\"]+)\""), form)),
            "079000000001\n079000000002\n");
    assertThat(proposed.statusCode()).as(proposed.body()).isEqualTo(303);

    var waiting = approver.get(BASE + "/console/blocklist");
    String approval =
        BASE
            + found(
                Pattern.compile("action=\"(/console/blocklist/[0-9a-f-]{36}/approval)\""),
                waiting.body());
    var other = approver.upload(approval, Map.of("_csrf", csrf(waiting.body())), "079000000001\n");
    assertThat(other.statusCode()).isEqualTo(409);
    var approved =
        approver.upload(
            approval, Map.of("_csrf", csrf(waiting.body())), "079000000002\n079000000001\n");
    assertThat(approved.statusCode()).as(approved.body()).isEqualTo(303);
    assertThat(approver.get(BASE + "/console/blocklist").body()).contains("No list waits.");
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

    /** Submits a form that carries one file. */
    HttpResponse<String> upload(String address, Map<String, String> fields, String content) {
      String boundary = "form-boundary-of-the-test";
      var body = new StringBuilder();
      fields.forEach((name, value) ->
          body.append("--" + boundary + "\r\n")
              .append("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n")
              .append(value + "\r\n"));
      body.append("--" + boundary + "\r\n")
          .append("Content-Disposition: form-data; name=\"file\"; filename=\"list.txt\"\r\n")
          .append("Content-Type: text/plain\r\n\r\n")
          .append(content + "\r\n--" + boundary + "--\r\n");
      return send(
          address,
          HttpRequest.newBuilder(URI.create(address))
              .header("Content-Type", "multipart/form-data; boundary=" + boundary)
              .POST(HttpRequest.BodyPublishers.ofString(body.toString())));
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
                    "e2e-" + person.toLowerCase(java.util.Locale.ROOT).replace('_', '-'),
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
