package com.kbi.console.adapter.in.web;

import com.kbi.console.application.model.HoldRequest;
import com.kbi.console.application.port.in.HoldUseCase;
import com.kbi.console.domain.HoldChange;
import com.kbi.console.domain.HoldReason;
import com.kbi.console.domain.HoldStatus;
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

/** Legal hold requests: auditors read them, compliance also acts (PRD-004 FR-021, FR-022). */
@Controller
@RequestMapping("/console/holds")
public class HoldController {
  private static final Pattern CURSOR = Pattern.compile("[0-9]{1,18}_[0-9a-f-]{36}");

  private final HoldUseCase holds;

  /** Creates the controller. */
  public HoldController(HoldUseCase holds) {
    this.holds = holds;
  }

  @GetMapping
  String list(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @RequestParam(defaultValue = "PENDING_CONFIRMATION") HoldStatus status,
      @RequestParam @Nullable String cursor,
      Model model) {
    String from = cursor != null && CURSOR.matcher(cursor).matches() ? cursor : null;
    model.addAttribute("page", holds.list(signedIn.id(), status, from));
    model.addAttribute("status", status);
    model.addAttribute("statuses", HoldStatus.values());
    model.addAttribute("changes", HoldChange.values());
    model.addAttribute("reasons", HoldReason.values());
    return "console/holds";
  }

  @PostMapping
  RedirectView request(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @RequestParam UUID applicationId,
      @RequestParam HoldChange change,
      @RequestParam HoldReason reasonCode,
      @RequestParam String caseReference) {
    holds.request(
        signedIn.id(), new HoldRequest(applicationId, change, reasonCode, caseReference.strip()));
    return Redirects.to("/console/holds");
  }

  @PostMapping("/{requestId}/confirmation")
  RedirectView confirm(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID requestId) {
    holds.confirm(signedIn.id(), requestId);
    return Redirects.to("/console/holds");
  }
}
