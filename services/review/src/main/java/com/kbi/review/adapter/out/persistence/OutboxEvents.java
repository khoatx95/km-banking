package com.kbi.review.adapter.out.persistence;

import com.kbi.review.application.port.out.Events;
import com.kbi.review.domain.Proposal;
import com.kbi.review.domain.ReviewCase;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The events of review, as CloudEvents in the outbox. */
public class OutboxEvents implements Events {
  private final Outbox outbox;

  /** Creates the events from the outbox. */
  public OutboxEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void caseDecided(ReviewCase decided) {
    Proposal proposal = Objects.requireNonNull(decided.proposal(), "proposal");
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", decided.commandId().toString());
    var recovery = decided.recovery();
    if (recovery != null) {
      data.put("recoveryId", recovery.recoveryId().toString());
    }
    data.put("outcome", proposal.reason().outcome().name());
    data.put("reasonCodes", List.of(proposal.reason().code()));
    // A channel of its own: nothing that opens accounts hears of a recovery (SAD-005).
    String name = recovery == null ? "case-decided" : "recovery-decided";
    outbox.write(name, decided.applicationId(), 1, data);
  }
}
