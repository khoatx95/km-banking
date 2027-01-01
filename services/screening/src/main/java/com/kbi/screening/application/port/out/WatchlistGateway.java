package com.kbi.screening.application.port.out;

import com.kbi.screening.application.model.Applicant;
import com.kbi.screening.application.model.WatchlistResult;
import java.util.Optional;
import java.util.UUID;

/** The sanctions and politically exposed person lists, reached through integration. */
public interface WatchlistGateway {
  /** The possible matches; empty when the lists cannot be searched now. */
  Optional<WatchlistResult> search(UUID applicationId, String reference, Applicant applicant);
}
