package com.kbi.console.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Gives every page the person of the session, for its menu. */
@ControllerAdvice
public class ModelAdvice {
  private static final Times TIMES = new Times();

  @ModelAttribute("times")
  Times times() {
    return TIMES;
  }

  @ModelAttribute("staff")
  @Nullable SignedInSession staff(HttpServletRequest request) {
    return request.getAttribute(SignedInSession.ATTRIBUTE) instanceof SignedInSession signedIn
        ? signedIn
        : null;
  }
}
