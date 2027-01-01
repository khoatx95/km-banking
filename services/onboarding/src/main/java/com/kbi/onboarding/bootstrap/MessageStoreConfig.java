package com.kbi.onboarding.bootstrap;

import com.kbi.onboarding.adapter.out.persistence.JdbcHousekeeping;
import com.kbi.onboarding.adapter.out.persistence.JdbcInbox;
import com.kbi.onboarding.adapter.out.persistence.Outbox;
import com.kbi.onboarding.adapter.out.persistence.OutboxAuditTrail;
import com.kbi.onboarding.adapter.out.persistence.OutboxEvents;
import com.kbi.onboarding.application.port.out.AuditTrail;
import com.kbi.onboarding.application.port.out.CurrentTrace;
import com.kbi.onboarding.application.port.out.Events;
import com.kbi.onboarding.application.port.out.Inbox;
import com.kbi.onboarding.application.port.out.MessageHousekeeping;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** Chooses the implementations of the inbox, outbox and audit trail. */
@Configuration(proxyBeanMethods = false)
class MessageStoreConfig {
  @Bean
  Inbox inbox(JdbcClient jdbc) {
    return new JdbcInbox(jdbc);
  }

  @Bean
  MessageHousekeeping housekeeping(JdbcClient jdbc, ServiceProperties properties) {
    return new JdbcHousekeeping(jdbc, properties.relaySlot());
  }

  @Bean
  Outbox outbox(JdbcClient jdbc, JsonMapper json, CurrentTrace trace, Clock clock) {
    return new Outbox(jdbc, json, trace, clock);
  }

  @Bean
  Events events(Outbox outbox) {
    return new OutboxEvents(outbox);
  }

  @Bean
  AuditTrail auditTrail(JdbcClient jdbc, Outbox outbox) {
    return new OutboxAuditTrail(jdbc, outbox);
  }
}
