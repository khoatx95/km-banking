package com.kbi.application.bootstrap;

import com.kbi.application.adapter.out.persistence.FieldCipher;
import com.kbi.application.adapter.out.persistence.JdbcApplicationRecords;
import com.kbi.application.adapter.out.persistence.JdbcConsents;
import com.kbi.application.adapter.out.persistence.JdbcCustomerData;
import com.kbi.application.adapter.out.persistence.JdbcHousekeeping;
import com.kbi.application.adapter.out.persistence.JdbcInbox;
import com.kbi.application.adapter.out.persistence.JdbcRequestKeys;
import com.kbi.application.adapter.out.persistence.JdbcRetention;
import com.kbi.application.adapter.out.persistence.OutboxAuditTrail;
import com.kbi.application.adapter.out.persistence.TransactionalUnitOfWork;
import com.kbi.application.application.port.out.ApplicationRecords;
import com.kbi.application.application.port.out.AuditTrail;
import com.kbi.application.application.port.out.ConsentRepository;
import com.kbi.application.application.port.out.CurrentTrace;
import com.kbi.application.application.port.out.CustomerDataRepository;
import com.kbi.application.application.port.out.Inbox;
import com.kbi.application.application.port.out.MessageHousekeeping;
import com.kbi.application.application.port.out.RequestKeys;
import com.kbi.application.application.port.out.RetentionRepository;
import com.kbi.application.application.port.out.UnitOfWork;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** Chooses the implementations of the storage ports. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  FieldCipher fieldCipher(ServiceProperties properties) {
    var encryption = properties.encryption();
    return new FieldCipher(
        encryption.keys(), encryption.activeVersion(), encryption.fingerprintKey());
  }

  @Bean
  UnitOfWork unitOfWork() {
    return new TransactionalUnitOfWork();
  }

  @Bean
  ApplicationRecords applicationRecords(JdbcClient jdbc) {
    return new JdbcApplicationRecords(jdbc);
  }

  @Bean
  ConsentRepository consentRepository(JdbcClient jdbc) {
    return new JdbcConsents(jdbc);
  }

  @Bean
  CustomerDataRepository customerDataRepository(
      JdbcClient jdbc, FieldCipher cipher, JsonMapper json) {
    return new JdbcCustomerData(jdbc, cipher, json);
  }

  @Bean
  RequestKeys requestKeys(JdbcClient jdbc) {
    return new JdbcRequestKeys(jdbc);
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

  @Bean
  AuditTrail auditTrail(JdbcClient jdbc, JsonMapper json, CurrentTrace trace, Clock clock) {
    return new OutboxAuditTrail(jdbc, json, trace, clock);
  }
}
