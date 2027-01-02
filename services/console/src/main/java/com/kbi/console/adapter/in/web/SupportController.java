package com.kbi.console.adapter.in.web;

import com.kbi.console.application.port.in.SupportUseCase;
import com.kbi.console.domain.SupportReason;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The page of support (PRD-005 FR-002, FR-017). The number arrives in the body of a form and is
 * neither shown again nor put into an address; the answer says only whether there was an account.
 */
@Controller
@RequestMapping("/console/support")
public class SupportController {
  private static final String VIEW = "console/support";
  private static final String OUTCOME = "outcome";

  private final SupportUseCase support;

  /** Creates the controller. */
  public SupportController(SupportUseCase support) {
    this.support = support;
  }

  @GetMapping
  String page(Model model) {
    return form(model);
  }

  @PostMapping("/suspensions")
  String suspend(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @RequestParam String phoneNumber,
      @RequestParam SupportReason reasonCode,
      Model model) {
    model.addAttribute(OUTCOME, support.suspend(signedIn.id(), phoneNumber, reasonCode));
    return form(model);
  }

  @PostMapping("/objections")
  String object(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @RequestParam String phoneNumber,
      Model model) {
    model.addAttribute(OUTCOME, support.object(signedIn.id(), phoneNumber));
    return form(model);
  }

  private static String form(Model model) {
    model.addAttribute("reasons", SupportReason.values());
    return VIEW;
  }
}
