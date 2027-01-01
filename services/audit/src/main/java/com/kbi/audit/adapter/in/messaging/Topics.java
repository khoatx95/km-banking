package com.kbi.audit.adapter.in.messaging;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/** The topics of the configured services, and the dead-letter topics of this consumer. */
public record Topics(List<String> services) {
  /** The events that say how far an application is. */
  public static final String STATUS_CHANGED = "onboarding.status-changed.v1";

  /** The events that say an account is closed. */
  public static final String ACCOUNT_CLOSED = "provisioning.account-closed.v1";

  /** Keeps its own copy of the list. */
  public Topics {
    services = List.copyOf(services);
  }

  /** The audit event topic of each service. */
  public String[] auditRecorded() {
    return topics(".audit-recorded.v1");
  }

  /** The checkpoint topic of each service. */
  public String[] checkpoints() {
    return topics(".audit-checkpointed.v1");
  }

  /** The dead-letter topics a replay reads: of audit events and of the end of applications. */
  public String[] deadLetters() {
    return Stream.concat(Arrays.stream(auditRecorded()), Stream.of(STATUS_CHANGED, ACCOUNT_CLOSED))
        .map(Topics::deadLetterOf)
        .toArray(String[]::new);
  }

  /** Checkpoints are not replayed, because the next one replaces them. */
  public String[] checkpointDeadLetters() {
    return Arrays.stream(checkpoints()).map(Topics::deadLetterOf).toArray(String[]::new);
  }

  /** {@code audit.<source-service>-<event-name>.v<major>.dlt} (SAD-003 Contracts). */
  public static String deadLetterOf(String topic) {
    return "audit." + topic.replaceFirst("\\.", "-") + ".dlt";
  }

  private String[] topics(String suffix) {
    return services.stream().map(service -> service + suffix).toArray(String[]::new);
  }
}
