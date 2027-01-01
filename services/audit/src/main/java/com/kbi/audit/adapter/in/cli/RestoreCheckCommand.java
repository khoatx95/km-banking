package com.kbi.audit.adapter.in.cli;

import com.kbi.audit.application.model.VerificationResult;
import com.kbi.audit.application.port.in.CheckRestoredCopyUseCase;
import com.kbi.audit.domain.ChainBreak;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The check of a restored backup that the restore drill runs. Its result is one log message, {@code
 * restore-check|passed|<position>} or {@code restore-check|failed|<position>|<reason>}.
 */
public class RestoreCheckCommand {
  private static final Logger LOG = LoggerFactory.getLogger(RestoreCheckCommand.class);

  private final CheckRestoredCopyUseCase check;

  /** Creates the command over the use case. */
  public RestoreCheckCommand(CheckRestoredCopyUseCase check) {
    this.check = check;
  }

  /** Checks a copy whose backup was taken at {@code takenAt}, an ISO-8601 instant. */
  public boolean run(String takenAt) {
    VerificationResult result = check.check(Instant.parse(takenAt));
    ChainBreak difference = result.difference();
    if (difference == null) {
      LOG.info("restore-check|passed|{}", result.checkedTo());
      return true;
    }
    LOG.error("restore-check|failed|{}|{}", difference.position(), difference.reason());
    return false;
  }
}
