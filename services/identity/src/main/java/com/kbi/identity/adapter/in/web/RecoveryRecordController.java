package com.kbi.identity.adapter.in.web;

import com.kbi.identity.application.model.RecoveryRecord;
import com.kbi.identity.application.port.in.RecoveryAccessUseCase;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** What document needs to accept and serve the files of a recovery. */
@RestController
class RecoveryRecordController {
  private final RecoveryAccessUseCase access;

  RecoveryRecordController(RecoveryAccessUseCase access) {
    this.access = access;
  }

  @GetMapping("/v1/recoveries/{recoveryId}")
  RecoveryRecord find(@PathVariable UUID recoveryId) {
    return access.find(recoveryId);
  }
}
