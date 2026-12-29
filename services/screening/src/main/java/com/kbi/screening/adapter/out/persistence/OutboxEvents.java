package com.kbi.screening.adapter.out.persistence;

import com.kbi.screening.application.port.out.Events;
import com.kbi.screening.domain.Screening;
import java.util.LinkedHashMap;
import java.util.Map;

/** The events of screening, as CloudEvents in the outbox. */
public class OutboxEvents implements Events {
  private final Outbox outbox;

  /** Creates the events from the outbox. */
  public OutboxEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void screeningCompleted(Screening screening) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", screening.commandId().toString());
    data.put("outcome", screening.outcome().name());
    data.put("checkId", screening.checkId().toString());
    data.put("reasonCodes", screening.reasonCodes());
    outbox.write("check-completed", screening.applicationId(), 1, data);
  }
}
