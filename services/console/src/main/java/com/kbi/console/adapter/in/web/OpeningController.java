package com.kbi.console.adapter.in.web;

import com.kbi.console.application.model.OpenedFile;
import com.kbi.console.application.port.in.ReviewUseCase;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Opening a number or a file, each a form submission of the holder of the case. The value is part
 * of one page that is not stored; no address returns it again (SAD-004 Opening a number or a file).
 */
@Controller
@RequestMapping("/console/cases/{caseId}")
public class OpeningController {
  private final ReviewUseCase review;

  /** Creates the controller. */
  public OpeningController(ReviewUseCase review) {
    this.review = review;
  }

  @PostMapping("/identity")
  String identity(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID caseId,
      Model model) {
    model.addAttribute("identity", review.openIdentity(signedIn.id(), caseId));
    model.addAttribute("caseId", caseId);
    return "console/identity";
  }

  @PostMapping("/files/{fileId}")
  String file(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID caseId,
      @PathVariable UUID fileId,
      Model model) {
    OpenedFile file = review.openFile(signedIn.id(), caseId, fileId);
    String type = file.contentType().split(";", 2)[0].strip();
    switch (type) {
      case "image/jpeg", "image/png" ->
          model.addAttribute(
              "image",
              "data:" + type + ";base64," + Base64.getEncoder().encodeToString(file.bytes()));
      case "text/plain", "application/json" ->
          model.addAttribute("text", new String(file.bytes(), StandardCharsets.UTF_8));
      // Another type would need a plugin or a copy on disk, which the content policy refuses.
      default -> model.addAttribute("unshown", type);
    }
    model.addAttribute("caseId", caseId);
    return "console/file";
  }
}
