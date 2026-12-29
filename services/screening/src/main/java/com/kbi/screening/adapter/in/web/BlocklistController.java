package com.kbi.screening.adapter.in.web;

import com.kbi.screening.application.port.in.BlocklistUseCase;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The import of the blocklist by one person and its approval by another. */
@RestController
@RequestMapping("/v1/blocklist-imports")
class BlocklistController {
  private final BlocklistUseCase blocklist;

  BlocklistController(BlocklistUseCase blocklist) {
    this.blocklist = blocklist;
  }

  @PutMapping("/{importId}")
  ImportResponse propose(
      Principal person, @PathVariable UUID importId, @Valid @RequestBody BlocklistBody body) {
    return ImportResponse.of(blocklist.propose(person.getName(), importId, body.identityNumbers()));
  }

  @PostMapping("/{importId}/approval")
  ImportResponse approve(Principal person, @PathVariable UUID importId) {
    return ImportResponse.of(blocklist.approve(person.getName(), importId));
  }
}
