package com.kbi.risk.adapter.out.persistence;

import com.kbi.risk.application.port.out.Events;
import com.kbi.risk.domain.RiskDecision;
import java.util.LinkedHashMap;
import java.util.Map;

/** The events of risk, as CloudEvents in the outbox. */
public class OutboxEvents implements Events {
  private final Outbox outbox;

  /** Creates the events from the outbox. */
  public OutboxEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void decisionMade(RiskDecision decision) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", decision.commandId().toString());
    data.put("outcome", decision.verdict().outcome().name());
    data.put("decisionId", decision.decisionId().toString());
    data.put("reasonCodes", decision.verdict().reasonCodes());
    outbox.write("decision-made", decision.applicationId(), 1, data);
  }
}
