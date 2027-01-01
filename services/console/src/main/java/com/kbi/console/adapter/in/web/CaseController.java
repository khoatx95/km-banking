package com.kbi.console.adapter.in.web;

import com.kbi.console.application.model.CaseDetails;
import com.kbi.console.application.port.in.ReviewUseCase;
import com.kbi.console.domain.Reason;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import java.time.Clock;
import java.util.UUID;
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

/** The case queue, a case and its steps (PRD-004 FR-015 to FR-017). Reviewers only. */
@Controller
@RequestMapping("/console/cases")
public class CaseController {
  private final ReviewUseCase review;
  private final Clock clock;

  /** Creates the controller. */
  public CaseController(ReviewUseCase review, Clock clock) {
    this.review = review;
    this.clock = clock;
  }

  @GetMapping
  String queue(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @RequestParam @Nullable UUID cursor,
      Model model) {
    model.addAttribute(
        "page", review.queue(signedIn.id(), cursor == null ? null : cursor.toString()));
    model.addAttribute("now", clock.instant());
    return "console/queue";
  }

  @GetMapping("/{caseId}")
  String details(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID caseId,
      Model model) {
    CaseDetails details = review.details(signedIn.id(), caseId);
    model.addAttribute("details", details);
    model.addAttribute("reasons", Reason.values());
    model.addAttribute("now", clock.instant());
    return "console/case";
  }

  @PostMapping("/{caseId}/take")
  RedirectView take(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID caseId) {
    review.take(signedIn.id(), caseId);
    return toCase(caseId);
  }

  @PostMapping("/{caseId}/release")
  RedirectView release(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID caseId) {
    review.release(signedIn.id(), caseId);
    return Redirects.to("/console/cases");
  }

  @PostMapping("/{caseId}/proposal")
  RedirectView propose(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID caseId,
      @RequestParam String reason) {
    review.propose(
        signedIn.id(),
        caseId,
        Reason.of(reason).orElseThrow(() -> new RefusedException(Refusal.INVALID)));
    return Redirects.to("/console/cases");
  }

  @PostMapping("/{caseId}/confirmation")
  RedirectView confirm(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID caseId,
      @RequestParam boolean agreed) {
    review.confirm(signedIn.id(), caseId, agreed);
    return Redirects.to("/console/cases");
  }

  private static RedirectView toCase(UUID caseId) {
    return Redirects.to("/console/cases/" + caseId);
  }
}
