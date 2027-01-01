package com.kbi.provisioning.adapter.in.web;

import com.kbi.provisioning.application.model.OpeningStatus;
import com.kbi.provisioning.application.port.in.OpeningStatusUseCase;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The operator's view of an account opening. */
@RestController
class OpeningController {
  private final OpeningStatusUseCase openings;

  OpeningController(OpeningStatusUseCase openings) {
    this.openings = openings;
  }

  @GetMapping("/v1/applications/{applicationId}/account-opening")
  OpeningStatus read(@PathVariable UUID applicationId) {
    return openings.of(applicationId);
  }
}
