package com.kbi.document.adapter.out.persistence;

import com.kbi.document.application.port.out.Events;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The events of the document service, as CloudEvents in the outbox. */
public class OutboxEvents implements Events {
  private final Outbox outbox;

  /** Creates the events from the outbox. */
  public OutboxEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void termsSigned(UUID applicationId, UUID commandId, String termsDigest) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", commandId.toString());
    data.put("termsDigest", termsDigest);
    outbox.write("terms-signed", applicationId, 1, data);
  }

  @Override
  public void termsVoided(UUID applicationId, UUID commandId) {
    outbox.write("terms-voided", applicationId, 1, Map.of("commandId", commandId.toString()));
  }
}
