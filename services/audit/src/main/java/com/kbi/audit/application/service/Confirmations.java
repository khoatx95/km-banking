package com.kbi.audit.application.service;

import com.kbi.audit.application.port.out.LegalHoldRepository;
import com.kbi.audit.application.port.out.RetentionRepository;
import com.kbi.audit.domain.AuditEvent;
import java.util.UUID;

/** What a service's audit event confirms: an erasure, or an applied legal hold. */
public class Confirmations {
  private final RetentionRepository retention;
  private final LegalHoldRepository holds;

  /** Creates the confirmations from its collaborators. */
  public Confirmations(RetentionRepository retention, LegalHoldRepository holds) {
    this.retention = retention;
    this.holds = holds;
  }

  void apply(AuditEvent event) {
    String action = event.fact().action();
    UUID applicationId = event.applicationId();
    String reference = event.fact().reference();
    if (action.equals("application-erased") && applicationId != null) {
      retention.erasedBy(applicationId, event.origin().service());
    } else if (action.equals("legal-hold-applied") && reference != null) {
      holds
          .find(UUID.fromString(reference))
          .ifPresent(request -> holds.applied(request.id(), event.origin().service()));
    }
  }
}
