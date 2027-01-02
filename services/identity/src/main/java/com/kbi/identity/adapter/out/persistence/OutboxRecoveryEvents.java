package com.kbi.identity.adapter.out.persistence;

import com.kbi.identity.application.port.out.RecoveryEvents;
import com.kbi.identity.domain.Objection;
import com.kbi.identity.domain.Recovery;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The events of the recoveries, written to the outbox. */
public class OutboxRecoveryEvents implements RecoveryEvents {
  private static final String RECOVERY_ID = "recoveryId";

  private final Outbox outbox;

  /** Creates it from its collaborators. */
  public OutboxRecoveryEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void statusChanged(Recovery recovery) {
    Map<String, Object> data = data(recovery);
    data.put("status", recovery.status().name());
    write("recovery-status-changed", recovery, data);
  }

  @Override
  public void checkRequested(Recovery recovery, UUID commandId) {
    write("recovery-check-requested", recovery, command(recovery, commandId));
  }

  @Override
  public void reviewRequested(
      Recovery recovery, UUID commandId, UUID checkId, List<String> reasons) {
    Map<String, Object> data = command(recovery, commandId);
    data.put("checkId", checkId.toString());
    data.put("reasonCodes", reasons);
    Objection objection = recovery.objection();
    if (objection != null) {
      Map<String, Object> raised = new LinkedHashMap<>();
      raised.put("source", objection.source().name());
      raised.put("at", objection.at().truncatedTo(ChronoUnit.MICROS).toString());
      raised.put("duringWait", objection.duringWait());
      if (objection.staff() != null) {
        raised.put("staff", objection.staff());
      }
      data.put("objection", raised);
    }
    write("recovery-review-requested", recovery, data);
  }

  @Override
  public void credentialsReplaced(Recovery recovery, String reasonCode, Instant at) {
    Map<String, Object> data = data(recovery);
    data.put("reasonCode", reasonCode);
    data.put("replacedAt", at.truncatedTo(ChronoUnit.MICROS).toString());
    write("credentials-replaced", recovery, data);
  }

  private void write(String name, Recovery recovery, Map<String, Object> data) {
    outbox.write(name, recovery.applicationId(), recovery.version(), data);
  }

  private static Map<String, Object> data(Recovery recovery) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put(RECOVERY_ID, recovery.id().toString());
    return data;
  }

  private static Map<String, Object> command(Recovery recovery, UUID commandId) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", commandId.toString());
    data.put(RECOVERY_ID, recovery.id().toString());
    return data;
  }
}
