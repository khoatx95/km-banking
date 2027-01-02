package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.model.OwnerCheck;
import com.kbi.identity.application.port.out.Events;
import com.kbi.identity.domain.SuspensionCause;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The results as events, with references and outcomes only. */
public class OutboxEvents implements Events {
  private final Outbox outbox;

  /** Creates the events from their outbox. */
  public OutboxEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void phoneOwnerChecked(UUID applicationId, OwnerCheck check) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", check.commandId().toString());
    data.put("outcome", check.outcome().name());
    outbox.write("phone-owner-checked", applicationId, 1, data);
  }

  @Override
  public void credentialsSuspended(UUID applicationId, SuspensionCause cause) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("cause", cause.name());
    outbox.write("credentials-suspended", applicationId, 1, data);
  }

  @Override
  public void credentialDisabled(UUID applicationId, UUID commandId) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", commandId.toString());
    outbox.write("credential-disabled", applicationId, 1, data);
  }
}
