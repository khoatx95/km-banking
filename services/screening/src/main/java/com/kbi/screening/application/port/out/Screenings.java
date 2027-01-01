package com.kbi.screening.application.port.out;

import com.kbi.screening.domain.Screening;
import java.util.Optional;
import java.util.UUID;

/** The finished screenings. */
public interface Screenings {
  /** Stores a screening with its matches. */
  void save(Screening screening);

  /** The screening that answered the command. */
  Optional<Screening> answering(UUID applicationId, UUID commandId);

  /** The screening with the check ID. */
  Optional<Screening> find(UUID checkId);
}
