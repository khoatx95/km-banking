package com.kbi.audit.application.port.out;

import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.SourceProgress;
import java.util.List;
import java.util.Map;

/** How far each service's audit sequence has arrived. */
public interface SourceRepository {
  /** Advances the progress of the services of these events. */
  void received(List<AuditEvent> events);

  /** Stores the number a service says it committed. */
  void checkpoint(String service, long committed);

  /** The progress of each service heard from. */
  Map<String, SourceProgress> progress();

  /** Stores since when a service has had a gap. */
  void observed(SourceProgress progress);
}
