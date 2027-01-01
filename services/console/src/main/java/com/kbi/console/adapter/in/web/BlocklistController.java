package com.kbi.console.adapter.in.web;

import com.kbi.console.application.port.in.BlocklistUseCase;
import com.kbi.console.domain.BlocklistFile;
import com.kbi.console.domain.Refusal;
import com.kbi.console.domain.RefusedException;
import com.kbi.console.domain.UnreadableListException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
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
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.view.RedirectView;

/**
 * The proposal and approval of a blocklist (PRD-004 FR-023 to FR-025). Compliance only. A file is
 * read in memory and passed on; no page shows a number of it.
 */
@Controller
@RequestMapping("/console/blocklist")
public class BlocklistController {
  private static final Pattern CURSOR = Pattern.compile("[0-9]{1,18}");
  // 50,000 numbers with line ends fit (SAD-004).
  private static final long LARGEST_FILE = 1024 * 1024;

  private final BlocklistUseCase blocklist;

  /** Creates the controller. */
  public BlocklistController(BlocklistUseCase blocklist) {
    this.blocklist = blocklist;
  }

  @GetMapping
  String page(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @RequestParam @Nullable String cursor,
      Model model) {
    String from = cursor != null && CURSOR.matcher(cursor).matches() ? cursor : null;
    model.addAttribute("page", blocklist.waiting(signedIn.id(), from));
    // The ID of the proposal is part of the form, so that sending it twice proposes once.
    model.addAttribute("importId", UUID.randomUUID());
    return "console/blocklist";
  }

  @PostMapping
  RedirectView propose(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @RequestParam UUID importId,
      @RequestParam MultipartFile file) {
    blocklist.propose(signedIn.id(), importId, numbers(file));
    return Redirects.to("/console/blocklist");
  }

  @PostMapping("/{importId}/approval")
  RedirectView approve(
      @RequestAttribute(SignedInSession.ATTRIBUTE) SignedInSession signedIn,
      @PathVariable UUID importId,
      @RequestParam MultipartFile file) {
    blocklist.approve(signedIn.id(), importId, numbers(file));
    return Redirects.to("/console/blocklist");
  }

  private static List<String> numbers(MultipartFile file) {
    String name = file.getOriginalFilename();
    if (name == null || name.isEmpty()) {
      throw new RefusedException(Refusal.INVALID);
    }
    if (file.getSize() > LARGEST_FILE) {
      throw UnreadableListException.tooLong();
    }
    try {
      return BlocklistFile.numbers(file.getBytes());
    } catch (IOException failed) {
      throw new UncheckedIOException(failed);
    }
  }
}
