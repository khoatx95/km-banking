package com.kbi.console.adapter.in.web;

import com.kbi.console.application.model.SignInStart;
import com.kbi.console.application.port.in.SessionUseCase;
import com.kbi.console.application.port.in.SignInUseCase;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;

/** Sign-in and sign-out. Addresses are relative, so they hold behind the gateway too. */
@Controller
public class SignInController {
  private final SignInUseCase signIns;
  private final SessionUseCase sessions;

  /** Creates the controller. */
  public SignInController(SignInUseCase signIns, SessionUseCase sessions) {
    this.signIns = signIns;
    this.sessions = sessions;
  }

  @GetMapping("/console/sign-in")
  ResponseEntity<Void> start() {
    SignInStart started = signIns.start();
    return ResponseEntity.status(HttpStatus.FOUND)
        .location(started.address())
        .header(HttpHeaders.SET_COOKIE, Cookies.signIn(started.state()))
        .build();
  }

  @GetMapping("/console/callback")
  ResponseEntity<Void> complete(
      @RequestParam @Nullable String state,
      @RequestParam @Nullable String code,
      HttpServletRequest request) {
    String browserState = Cookies.value(request, Cookies.SIGN_IN).orElse(null);
    if (state == null || code == null || browserState == null) {
      // Keycloak refused, or the answer does not belong to a sign-in of this browser.
      throw new RefusedException(Refusal.SIGN_IN);
    }
    String id = signIns.complete(state, browserState, code);
    return ResponseEntity.status(HttpStatus.SEE_OTHER)
        .location(URI.create("/console"))
        .header(HttpHeaders.SET_COOKIE, Cookies.ofSession(id))
        .header(HttpHeaders.SET_COOKIE, Cookies.removed(Cookies.SIGN_IN))
        .build();
  }

  @PostMapping("/console/sign-out")
  ResponseEntity<Void> signOut(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn) {
    sessions.signOut(signedIn.id());
    return ResponseEntity.status(HttpStatus.SEE_OTHER)
        .location(URI.create("/console/signed-out"))
        .header(HttpHeaders.SET_COOKIE, Cookies.removed(Cookies.SESSION))
        .header("Clear-Site-Data", "\"cache\", \"storage\"")
        .build();
  }

  @GetMapping("/console/signed-out")
  String signedOut() {
    return "console/signed-out";
  }
}
