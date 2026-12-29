package com.kbi.onboarding.adapter.out.persistence;

import com.kbi.onboarding.application.port.out.Events;
import com.kbi.onboarding.domain.Step;
import com.kbi.onboarding.domain.Terms;
import com.kbi.onboarding.domain.Workflow;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The commands and status changes as events. A command carries the application ID, its command ID
 * and references only, so no personal data enters Kafka (SAD-001 Commands and results).
 */
public class OutboxEvents implements Events {
  private final Outbox outbox;

  /** Creates the events from their outbox. */
  public OutboxEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void command(Workflow workflow, Step step, UUID commandId, Terms terms) {
    var checks = workflow.checks();
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("commandId", commandId.toString());
    switch (step) {
      case DECISION -> {
        put(data, "ekycCheckId", checks.ekycCheckId());
        put(data, "screeningCheckId", checks.screeningCheckId());
      }
      case REVIEW -> put(data, "decisionId", checks.decisionId());
      case SIGNING -> {
        data.put("termsVersion", terms.version());
        data.put("termsDigest", terms.digest());
      }
      case PROVISIONING -> {
        put(data, "decisionId", checks.decisionId());
        put(data, "screeningCheckId", checks.screeningCheckId());
        put(data, "screenedAt", checks.screenedAt());
        put(data, "termsDigest", checks.signedTermsDigest());
      }
      default -> {
        // The application ID and the command are all the receiver needs.
      }
    }
    outbox.write(step.command(), workflow.id(), Math.max(1, workflow.sequence()), data);
  }

  @Override
  public void statusChanged(Workflow workflow) {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("status", workflow.status().name());
    data.put("decisionMade", workflow.checks().decisionMade());
    put(data, "reasonCode", workflow.reason());
    outbox.write("status-changed", workflow.id(), workflow.sequence(), data);
  }

  private static void put(Map<String, Object> data, String name, @Nullable Object value) {
    if (value != null) {
      data.put(name, value.toString());
    }
  }
}
