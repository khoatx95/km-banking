package com.kbi.integration.bootstrap;

import com.kbi.integration.adapter.out.persistence.JdbcCallbackStore;
import com.kbi.integration.adapter.out.persistence.JdbcHousekeeping;
import com.kbi.integration.adapter.out.persistence.JdbcInbox;
import com.kbi.integration.adapter.out.persistence.JdbcOperationStore;
import com.kbi.integration.adapter.out.persistence.JdbcRetention;
import com.kbi.integration.adapter.out.persistence.OutboxAuditTrail;
import com.kbi.integration.adapter.out.persistence.TransactionalUnitOfWork;
import com.kbi.integration.application.port.out.CallbackStore;
import com.kbi.integration.application.port.out.CurrentTrace;
import com.kbi.integration.application.port.out.Inbox;
import com.kbi.integration.application.port.out.MessageHousekeeping;
import com.kbi.integration.application.port.out.OperationStore;
import com.kbi.integration.application.port.out.RetentionRepository;
import com.kbi.integration.application.port.out.UnitOfWork;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** Chooses the implementations of the storage ports. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  UnitOfWork unitOfWork() {
    return new TransactionalUnitOfWork();
  }

  @Bean
  OperationStore operationStore(JdbcClient jdbc) {
    return new JdbcOperationStore(jdbc);
  }

  @Bean
  CallbackStore callbackStore(JdbcClient jdbc) {
    return new JdbcCallbackStore(jdbc);
  }

  @Bean
  RetentionRepository retentionRepository(JdbcClient jdbc) {
    return new JdbcRetention(jdbc);
  }

  @Bean
  Inbox inbox(JdbcClient jdbc) {
    return new JdbcInbox(jdbc);
  }

  @Bean
  MessageHousekeeping housekeeping(JdbcClient jdbc, ServiceProperties properties) {
    return new JdbcHousekeeping(jdbc, properties.relaySlot());
  }

  /** Writes the audit events and the result events. */
  @Bean
  OutboxAuditTrail outbox(JdbcClient jdbc, JsonMapper json, CurrentTrace trace, Clock clock) {
    return new OutboxAuditTrail(jdbc, json, trace, clock);
  }
}
