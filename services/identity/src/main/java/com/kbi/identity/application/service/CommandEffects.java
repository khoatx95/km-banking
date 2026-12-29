package com.kbi.identity.application.service;

import com.kbi.identity.application.model.Delivery;
import com.kbi.identity.application.model.OwnerCheck;
import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.Events;
import com.kbi.identity.application.port.out.RetentionRepository;
import com.kbi.identity.domain.AuditFact;
import com.kbi.identity.domain.Retention;
import java.time.Instant;
import java.util.UUID;

/** What the events of onboarding change, within the transaction of their inbox entry. */
public class CommandEffects {
  private static final String SERVICE = "identity";

  private final CredentialStores stores;
  private final Events events;
  private final RetentionRepository retention;
  private final AuditTrail audit;

  /** Creates the effects from their collaborators. */
  public CommandEffects(
      CredentialStores stores, Events events, RetentionRepository retention, AuditTrail audit) {
    this.stores = stores;
    this.events = events;
    this.retention = retention;
    this.audit = audit;
  }

  void ownerChecked(UUID applicationId, OwnerCheck check) {
    stores.ownerChecks().save(applicationId, check);
    events.phoneOwnerChecked(applicationId, check);
    audit.write(AuditFact.done(SERVICE, "phone-owner-checked"), applicationId);
  }

  void disable(UUID applicationId, UUID commandId) {
    stores.passkeys().disable(applicationId);
    stores.devices().disable(applicationId);
    events.credentialDisabled(applicationId, commandId);
    audit.write(AuditFact.done(SERVICE, "credential-disabled"), applicationId);
  }

  void status(Delivery delivery, String status, boolean decided, Instant at) {
    UUID applicationId = delivery.applicationId();
    retention.statusApplied(
        applicationId, Retention.endOf(status, decided, at).orElse(null), delivery.sequence());
    // Only onboarding can publish this status, after the account exists.
    if ("COMPLETED".equals(status) && stores.passkeys().activate(applicationId)) {
      audit.write(AuditFact.done(SERVICE, "passkey-activated"), applicationId);
    }
  }
}
