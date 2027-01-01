package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Who may read and change what, and what every answer tells the browser (SAD-004 Security). */
class SecurityIT extends Stack {
  private static final String ID = "5f0e3a52-6c77-4b57-9d8b-51a5d0b1f001";

  @Test
  @Tag("AUTHN-001")
  @Tag("AUTHN-003")
  @Tag("AUTHN-01")
  void withoutSessionEveryPageLeadsToSignIn() {
    for (String path :
        new String[] {"/console", "/console/cases", "/console/applications", "/console/x"}) {
      HttpResponse<String> answer = send(request(path).GET());

      assertThat(answer.statusCode()).as(path).isEqualTo(303);
      assertThat(answer.headers().firstValue("Location")).contains("/console/sign-in");
    }
    assertThat(REVIEW.received).isEmpty();
    assertThat(ONBOARDING.received).isEmpty();
  }

  @Test
  @Tag("AUTHN-002")
  void forgedCookieIsNoSession() {
    var answer =
        send(request("/console/cases").header("Cookie", "__Host-console=forged-value").GET());

    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(REVIEW.received).isEmpty();
  }

  @Test
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-005")
  @Tag("AUTHZ-02")
  @Tag("AUTHZ-04")
  @Tag("AUTHZ-06")
  void eachRoleReachesItsOwnPagesOnly() {
    REVIEW.responder = request -> Upstream.Reply.json(200, "{\"items\":[],\"nextCursor\":null}");
    Browser operator = signedIn("operator");
    Browser reviewer = signedIn("reviewer");

    assertThat(operator.get("/console/cases").statusCode()).isEqualTo(403);
    assertThat(reviewer.get("/console/applications").statusCode()).isEqualTo(403);
    assertThat(REVIEW.received).isEmpty();
    assertThat(ONBOARDING.received).isEmpty();
    assertThat(operator.get("/console").body())
        .contains("/console/applications")
        .doesNotContain("/console/cases");
    assertThat(reviewer.get("/console").body())
        .contains("/console/cases")
        .doesNotContain("/console/applications");
  }

  @Test
  @Tag("CONFIG-07")
  void anAddressThatNoRuleNamesIsRefused() {
    assertThat(signedIn("reviewer").get("/console/unknown").statusCode()).isEqualTo(403);
    assertThat(send(request("/v3/api-docs").GET()).statusCode()).isIn(303, 403, 404);
  }

  @Test
  @Tag("CONFIG-04")
  @Tag("AUTHZ-004")
  @Tag("AUTHZ-03")
  void changeWithoutTheFormTokenOfTheSessionIsRefused() {
    ONBOARDING.responder = request -> Upstream.Reply.json(200, "{\"items\":[]}");
    Browser mine = signedIn("operator");
    Browser other = signedIn("reviewer", "operator");
    String path = "/console/applications/" + ID + "/retry";
    ONBOARDING.received.clear();

    var none = mine.post(path, "");
    var anothers = mine.post(path, "_csrf=" + formToken(other.get("/console").body()));

    assertThat(none.statusCode()).isEqualTo(403);
    assertThat(anothers.statusCode()).isEqualTo(403);
    assertThat(ONBOARDING.received).isEmpty();
  }

  @Test
  void formOfAnEndedSessionLeadsToSignIn() {
    var answer =
        send(
            request("/console/applications/" + ID + "/retry")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("_csrf=old")));

    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(answer.headers().firstValue("Location")).contains("/console/sign-in");
  }

  @Test
  @Tag("CONFIG-01")
  void everyAnswerTellsTheBrowserToStoreAndLoadNothing() {
    var page = signedIn("reviewer").get("/console");

    assertThat(page.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
    assertThat(page.headers().firstValue("Content-Security-Policy").orElse(""))
        .contains("default-src 'none'", "img-src data:", "frame-ancestors 'none'");
    assertThat(page.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
    assertThat(page.headers().firstValue("X-Frame-Options")).contains("DENY");
    assertThat(page.headers().firstValue("Referrer-Policy")).contains("no-referrer");
    assertThat(page.body()).doesNotContain("<script", "http://", "https://");
    assertThat(page.headers().allValues("Set-Cookie")).isEmpty();
  }

  @Test
  @Tag("CONFIG-03")
  void noOtherOriginIsAllowed() {
    var preflight =
        send(
            request("/console/cases")
                .header("Origin", "https://attacker.example")
                .header("Access-Control-Request-Method", "POST")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody()));

    assertThat(preflight.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    assertThat(preflight.headers().firstValue("Access-Control-Allow-Credentials")).isEmpty();
  }

  @Test
  @Tag("CONFIG-02")
  void theStyleSheetIsTheOnlyFileServed() {
    assertThat(send(request("/console/console.css").GET()).statusCode()).isEqualTo(200);
    assertThat(send(request("/application.yaml").GET()).statusCode()).isIn(303, 403, 404);
  }

  @Test
  @Tag("INPUT-02")
  void bodyLargerThanFormIsRefused() {
    Browser operator = signedIn("operator");

    var answer = operator.post("/console/sign-out", "_csrf=" + "x".repeat(20_000));

    assertThat(answer.statusCode()).isEqualTo(413);
  }
}
