package com.kbi.console.application.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A legal hold request as audit lists it.
 *
 * @param requestId the request
 * @param applicationId the application
 * @param change whether the hold is to be placed or lifted
 * @param reasonCode why
 * @param caseReference the reference of the case
 * @param status how far it is
 * @param requestedBy the subject of who asked
 * @param requestedAt when
 * @param confirmedBy the subject of the second person, once there is one
 * @param awaitedServices the services that have not confirmed it yet
 */
public record Hold(
    UUID requestId,
    UUID applicationId,
    String change,
    String reasonCode,
    String caseReference,
    String status,
    String requestedBy,
    Instant requestedAt,
    @Nullable String confirmedBy,
    List<String> awaitedServices) {
  /** Keeps an unchangeable copy of the services. */
  public Hold {
    awaitedServices = List.copyOf(awaitedServices);
  }
}
