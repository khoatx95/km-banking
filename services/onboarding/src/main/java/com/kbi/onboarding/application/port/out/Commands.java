package com.kbi.onboarding.application.port.out;

import com.kbi.onboarding.application.model.OpenCommand;
import com.kbi.onboarding.domain.Step;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The commands of applications; at most one is open for each step. */
public interface Commands {
  /** Adds an open command, sent once; it is sent again at {@code nextSend}. */
  void open(UUID applicationId, OpenCommand command, @Nullable Instant nextSend);

  /** The open command with the ID. */
  Optional<OpenCommand> open(UUID applicationId, UUID commandId);

  /** The open commands of the application that are due to be sent again. */
  List<OpenCommand> due(UUID applicationId, Instant now);

  /** Counts a send and sets the next one. */
  void sent(UUID commandId, Instant nextSend);

  /** Closes the command of the step. */
  void close(UUID applicationId, Step step, Instant now);

  /** Closes every command of the application. */
  void closeAll(UUID applicationId, Instant now);
}
