package com.kbi.provisioning.adapter.out.persistence;

import com.kbi.provisioning.application.port.out.Events;
import com.kbi.provisioning.domain.ProvisioningRequest;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The events of provisioning, as CloudEvents in the outbox. */
public class OutboxEvents implements Events {
  private final Outbox outbox;

  /** Creates the events from the outbox. */
  public OutboxEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void accountCreated(ProvisioningRequest request) {
    write("account-created", request, answer(request));
  }

  @Override
  public void attemptsExhausted(ProvisioningRequest request, String reasonCode) {
    Map<String, Object> data = answer(request);
    data.put("reasonCodes", List.of(reasonCode));
    write("attempts-exhausted", request, data);
  }

  @Override
  public void accountClosed(ProvisioningRequest request, LocalDate closedOn) {
    Map<String, Object> data = answer(request);
    data.put("closedOn", closedOn.toString());
    write("account-closed", request, data);
  }

  private static Map<String, Object> answer(ProvisioningRequest request) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", request.command().commandId().toString());
    return data;
  }

  private void write(String name, ProvisioningRequest request, Map<String, Object> data) {
    outbox.write(name, request.applicationId(), request.progress().published(), data);
  }
}
