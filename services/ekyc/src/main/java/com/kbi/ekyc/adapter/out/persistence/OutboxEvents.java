package com.kbi.ekyc.adapter.out.persistence;

import com.kbi.ekyc.application.port.out.Events;
import com.kbi.ekyc.domain.EkycCheck;
import java.util.LinkedHashMap;
import java.util.Map;

/** The events of ekyc, as CloudEvents in the outbox. */
public class OutboxEvents implements Events {
  private final Outbox outbox;

  /** Creates the events from the outbox. */
  public OutboxEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void checkCompleted(EkycCheck check) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", check.commandId().toString());
    data.put("outcome", check.outcome().name());
    data.put("checkId", check.checkId().toString());
    data.put("reasonCodes", check.reasonCodes());
    outbox.write("check-completed", check.applicationId(), 1, data);
  }

  @Override
  public void recoveryChecked(EkycCheck check) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", check.commandId().toString());
    data.put("recoveryId", String.valueOf(check.recoveryId()));
    data.put("outcome", check.outcome().name());
    data.put("checkId", check.checkId().toString());
    outbox.write("recovery-checked", check.applicationId(), 1, data);
  }
}
