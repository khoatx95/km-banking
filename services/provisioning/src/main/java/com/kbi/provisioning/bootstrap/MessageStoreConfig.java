package com.kbi.provisioning.bootstrap;

import com.kbi.provisioning.adapter.out.persistence.JdbcHousekeeping;
import com.kbi.provisioning.adapter.out.persistence.JdbcInbox;
import com.kbi.provisioning.adapter.out.persistence.JdbcRetention;
import com.kbi.provisioning.adapter.out.persistence.Outbox;
import com.kbi.provisioning.adapter.out.persistence.OutboxAuditTrail;
import com.kbi.provisioning.adapter.out.persistence.OutboxEvents;
import com.kbi.provisioning.adapter.out.persistence.TransactionalUnitOfWork;
import com.kbi.provisioning.application.port.out.AuditTrail;
import com.kbi.provisioning.application.port.out.CurrentTrace;
import com.kbi.provisioning.application.port.out.Events;
import com.kbi.provisioning.application.port.out.Inbox;
import com.kbi.provisioning.application.port.out.MessageHousekeeping;
import com.kbi.provisioning.application.port.out.RetentionRepository;
import com.kbi.provisioning.application.port.out.UnitOfWork;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** Chooses the implementations of transactions, inbox, outbox, audit and retention. */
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

  @Bean
  UnitOfWork unitOfWork() {
    return new TransactionalUnitOfWork();
  }

  @Bean
  RetentionRepository retentionRepository(JdbcClient jdbc) {
    return new JdbcRetention(jdbc);
  }
}
