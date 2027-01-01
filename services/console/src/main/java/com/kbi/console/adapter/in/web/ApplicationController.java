package com.kbi.console.adapter.in.web;

import com.kbi.console.application.port.in.RecoveryUseCase;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.view.RedirectView;

/** Stopped applications (PRD-004 FR-018). Operators only; no data of a customer. */
@Controller
@RequestMapping("/console/applications")
public class ApplicationController {
  private static final Pattern CURSOR = Pattern.compile("[A-Za-z0-9_=-]{1,200}");

  private final RecoveryUseCase recovery;

  /** Creates the controller. */
  public ApplicationController(RecoveryUseCase recovery) {
    this.recovery = recovery;
  }

  @GetMapping
  String stopped(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @RequestParam @Nullable String cursor,
      Model model) {
    String from = cursor != null && CURSOR.matcher(cursor).matches() ? cursor : null;
    model.addAttribute("page", recovery.stopped(signedIn.id(), from));
    return "console/applications";
  }

  @PostMapping("/{applicationId}/retry")
  RedirectView retry(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID applicationId) {
    recovery.retry(signedIn.id(), applicationId);
    return Redirects.to("/console/applications");
  }

  // Giving up cannot be undone, so it takes a second page to confirm.
  @GetMapping("/{applicationId}/abandon")
  String confirmAbandon(@PathVariable UUID applicationId, Model model) {
    model.addAttribute("applicationId", applicationId);
    return "console/abandon";
  }

  @PostMapping("/{applicationId}/abandon")
  RedirectView abandon(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID applicationId) {
    recovery.abandon(signedIn.id(), applicationId);
    return Redirects.to("/console/applications");
  }
}
