package com.kbi.console.adapter.in.web;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.http.ResponseCookie;

/** The two cookies of the console, readable by no script and sent over TLS only (SAD-004). */
public final class Cookies {
  static final String SESSION = "__Host-console";
  static final String SIGN_IN = "__Host-console-sign-in";

  private Cookies() {}

  /** The value of the cookie with the name, if the request carries one. */
  static Optional<String> value(HttpServletRequest request, String name) {
    Cookie[] cookies = request.getCookies();
    if (cookies == null) {
      return Optional.empty();
    }
    return Arrays.stream(cookies)
        .filter(cookie -> name.equals(cookie.getName()))
        .map(Cookie::getValue)
        .findFirst();
  }

  /** The session cookie, which the browser forgets when it closes. */
  static String ofSession(String id) {
    return cookie(SESSION, id).build().toString();
  }

  /** The cookie that binds a sign-in to the browser that started it. */
  static String signIn(String state) {
    return cookie(SIGN_IN, state).maxAge(Duration.ofMinutes(5)).build().toString();
  }

  /** Removes the cookie with the name. */
  static String removed(String name) {
    return cookie(name, "").maxAge(Duration.ZERO).build().toString();
  }

  private static ResponseCookie.ResponseCookieBuilder cookie(String name, String value) {
    return ResponseCookie.from(name, value).path("/").secure(true).httpOnly(true).sameSite("Lax");
  }
}
