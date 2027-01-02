package com.kbi.identity.application.port.out;

import com.kbi.identity.application.model.OpenRecoveryCommand;
import com.kbi.identity.application.model.OwnerCheckTask;
import com.kbi.identity.domain.RecoveryWork;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The commands of the recoveries; one is open for each step. */
public interface RecoveryCommands {
  /** Stores a command that is sent until it is answered. */
  void open(UUID recoveryId, OpenRecoveryCommand command, Instant nextSend);

  /** Whether the command of the step still waits for its answer. */
  boolean isOpen(UUID recoveryId, UUID commandId, RecoveryWork.Step step);

  /** Closes the open command of the step. */
  void close(UUID recoveryId, RecoveryWork.Step step);

  /** Closes every open command of the recovery. */
  void closeAll(UUID recoveryId);

  /** The commands that go to another service and are due again. */
  List<OpenRecoveryCommand> due(UUID recoveryId, Instant now);

  /** Counts a send and sets the next one. */
  void sent(UUID commandId, Instant nextSend);

  /** Takes a due SIM owner check, so that no other instance asks before its next time. */
  Optional<OwnerCheckTask> claimOwnerCheck(Instant now);
}
