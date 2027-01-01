package com.kbi.audit.application.port.out;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** When each application's records end, its hold, and the services that erased it. */
public interface RetentionRepository {
  /** Sets when the period of an application ends. */
  void ends(UUID applicationId, Instant at);

  /** Sets or lifts the legal hold. */
  void held(UUID applicationId, boolean held);

  /** Notes that a service erased an application. */
  void erasedBy(UUID applicationId, String service);

  /** Applications past their period, without a hold and not yet completed, with their end. */
  Map<UUID, Instant> due(Instant now);

  /** The services that erased an application. */
  Set<String> erasers(UUID applicationId);

  /** Notes that every service erased an application. */
  void completed(UUID applicationId, Instant at);
}
