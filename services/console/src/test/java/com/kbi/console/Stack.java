package com.kbi.console;

import com.kbi.console.bootstrap.ConsoleApplication;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The console with its real database, and Keycloak and the services it calls as servers over TLS.
 * The clock can be moved, to let sessions end.
 */
@SpringBootTest(
    classes = ConsoleApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "console.upkeep-interval=1h",
      "console.calls.identity-timeout=2s",
      "console.calls.service-timeout=2s",
      "management.opentelemetry.tracing.export.otlp.enabled=false",
      "management.otlp.metrics.export.enabled=false"
    })
@Import(Stack.Time.class)
abstract class Stack {
  static final FakeKeycloak KEYCLOAK = new FakeKeycloak();
  static final Upstream REVIEW = new Upstream();
  static final Upstream ONBOARDING = new Upstream();
  static final Upstream AUDIT = new Upstream();
  static final Upstream SCREENING = new Upstream();
  static final Upstream IDENTITY = new Upstream();
  static final MovingClock CLOCK = new MovingClock();
  static final String KEY =
      Base64.getEncoder()
          .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
  static final HttpClient CLIENT =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

  private static final Pattern FORM_TOKEN = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

  @LocalServerPort int port;
  @Autowired JdbcClient database;

  @TestConfiguration(proxyBeanMethods = false)
  static class Time {
    @Bean
    @Primary
    MovingClock movingClock() {
      return CLOCK;
    }
  }

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", Containers.POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.password", () -> "app-password");
    registry.add("spring.flyway.password", () -> "owner-password");
    registry.add("console.session-key", () -> KEY);
    registry.add("console.keycloak.issuer", () -> FakeKeycloak.ISSUER);
    registry.add("console.keycloak.authorization-uri", () -> "https://keycloak.test/authorize");
    registry.add("console.keycloak.token-uri", () -> KEYCLOAK.server.url() + "/token");
    registry.add("console.keycloak.logout-uri", () -> KEYCLOAK.server.url() + "/logout");
    registry.add("console.keycloak.jwk-set-uri", () -> KEYCLOAK.server.url() + "/certs");
    registry.add("console.keycloak.client-secret", () -> FakeKeycloak.SECRET);
    registry.add("console.services.review", REVIEW::url);
    registry.add("console.services.onboarding", ONBOARDING::url);
    registry.add("console.services.audit", AUDIT::url);
    registry.add("console.services.screening", SCREENING::url);
    registry.add("console.services.identity", IDENTITY::url);
    registry.add("console.ssl-bundle", () -> "platform");
    registry.add(
        "spring.ssl.bundle.pem.platform.truststore.certificate",
        () ->
            "file:"
                + Upstream.authorities(
                    KEYCLOAK.server, REVIEW, ONBOARDING, AUDIT, SCREENING, IDENTITY));
  }

  @BeforeEach
  @AfterEach
  void clean() {
    KEYCLOAK.reset();
    REVIEW.reset();
    ONBOARDING.reset();
    AUDIT.reset();
    SCREENING.reset();
    IDENTITY.reset();
    CLOCK.reset();
    database.sql("delete from staff_session").update();
    database.sql("delete from sign_in_attempt").update();
  }

  /** A browser with its session cookie. */
  record Browser(Stack stack, String cookie) {
    HttpResponse<String> get(String path) {
      return send(stack.request(path).header("Cookie", cookie).header("Accept", "text/html").GET());
    }

    /** Submits a form of the page, with the form token that the page carries. */
    HttpResponse<String> submit(String page, String path, String fields) {
      return post(
          path, "_csrf=" + formToken(get(page).body()) + (fields.isEmpty() ? "" : "&") + fields);
    }

    /** Submits a form of the page that carries one file, as a browser does. */
    HttpResponse<String> upload(
        String page, String path, Map<String, String> fields, String fileName, String content) {
      String token = formToken(get(page).body());
      return send(
          stack
              .request(path)
              .header("Cookie", cookie)
              .header("Accept", "text/html")
              .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
              .POST(
                  HttpRequest.BodyPublishers.ofString(
                      multipart(token, fields, fileName, content))));
    }

    HttpResponse<String> post(String path, String form) {
      return send(
          stack
              .request(path)
              .header("Cookie", cookie)
              .header("Accept", "text/html")
              .header("Content-Type", "application/x-www-form-urlencoded")
              .POST(HttpRequest.BodyPublishers.ofString(form)));
    }
  }

  private static final String BOUNDARY = "form-boundary-of-the-tests";

  static String multipart(
      String token, Map<String, String> fields, String fileName, String content) {
    var body = new StringBuilder();
    var all = new LinkedHashMap<String, String>();
    all.put("_csrf", token);
    all.putAll(fields);
    all.forEach((name, value) ->
        body.append("--" + BOUNDARY + "\r\n")
            .append("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n")
            .append(value + "\r\n"));
    body.append("--" + BOUNDARY + "\r\n")
        .append("Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n")
        .append("Content-Type: text/plain\r\n\r\n")
        .append(content + "\r\n--" + BOUNDARY + "--\r\n");
    return body.toString();
  }

  static String formToken(String page) {
    var found = FORM_TOKEN.matcher(page);
    if (!found.find()) {
      throw new AssertionError("the page has no form: " + page);
    }
    return found.group(1);
  }

  /** The first step of a sign-in: the redirect and the cookie that binds it. */
  record Started(Map<String, String> query, String cookie) {}

  Started start() {
    HttpResponse<String> response = send(request("/console/sign-in").GET());
    String location = response.headers().firstValue("Location").orElseThrow();
    String cookie = response.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
    return new Started(FakeKeycloak.form(URI.create(location).getRawQuery()), cookie);
  }

  HttpResponse<String> callback(Started started, String code) {
    return send(
        request("/console/callback?state=" + started.query().get("state") + "&code=" + code)
            .header("Cookie", started.cookie())
            .GET());
  }

  static FakeKeycloak.Login login(String... roles) {
    return new FakeKeycloak.Login(List.of(roles), "2", CLOCK.instant(), String.join("-", roles));
  }

  /** Signs a person with the roles in and returns their browser. */
  Browser signedIn(String... roles) {
    Started started = start();
    HttpResponse<String> answered =
        callback(started, KEYCLOAK.authorize(started.query(), login(roles)));
    String cookie =
        answered.headers().allValues("Set-Cookie").stream()
            .filter(value -> value.startsWith("__Host-console="))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no session: " + answered.body()))
            .split(";", 2)[0];
    return new Browser(this, cookie);
  }

  int sessionRows() {
    return database.sql("select count(*) from staff_session").query(Integer.class).single();
  }

  URI uri(String path) {
    return URI.create("http://127.0.0.1:" + port + path);
  }

  HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(uri(path));
  }

  static HttpResponse<String> send(HttpRequest.Builder request) {
    try {
      return CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    } catch (InterruptedException stopped) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(stopped);
    }
  }
}
