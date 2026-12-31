package com.kbi.console.adapter.in.web;

import com.kbi.console.application.port.in.AuditUseCase;
import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;

/** The audit search (PRD-004 FR-020). Auditors only. */
@Controller
public class AuditController {
  private static final Pattern CURSOR = Pattern.compile("[0-9]{1,18}");

  private final AuditUseCase audit;

  /** Creates the controller. */
  public AuditController(AuditUseCase audit) {
    this.audit = audit;
  }

  // The fields are in the address, so that the next page asks the same; no path or query is logged.
  @GetMapping("/console/audit")
  String search(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      AuditSearchForm form,
      @RequestParam @Nullable String cursor,
      HttpServletRequest request,
      Model model) {
    model.addAttribute("form", form);
    // audit records every search, so opening the page without one asks nothing.
    if (request.getQueryString() != null) {
      String from = cursor != null && CURSOR.matcher(cursor).matches() ? cursor : null;
      model.addAttribute("page", audit.search(signedIn.id(), form.query(), from));
    }
    return "console/audit";
  }
}
