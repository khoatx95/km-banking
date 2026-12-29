package com.kbi.audit.bootstrap;

import com.kbi.audit.adapter.out.persistence.JdbcHousekeeping;
import com.kbi.audit.adapter.out.persistence.JdbcLedger;
import com.kbi.audit.adapter.out.persistence.JdbcLedgerHistory;
import com.kbi.audit.adapter.out.persistence.JdbcLegalHolds;
import com.kbi.audit.adapter.out.persistence.JdbcPeriodRemoval;
import com.kbi.audit.adapter.out.persistence.JdbcRetention;
import com.kbi.audit.adapter.out.persistence.JdbcSources;
import com.kbi.audit.adapter.out.persistence.OutboxHoldEvents;
import com.kbi.audit.adapter.out.persistence.TransactionalUnitOfWork;
import com.kbi.audit.application.port.out.CurrentTrace;
import com.kbi.audit.application.port.out.HoldEventPublisher;
import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.application.port.out.LegalHoldRepository;
import com.kbi.audit.application.port.out.MessageHousekeeping;
import com.kbi.audit.application.port.out.PeriodRemovalRepository;
import com.kbi.audit.application.port.out.RetentionRepository;
import com.kbi.audit.application.port.out.SourceRepository;
import com.kbi.audit.application.port.out.UnitOfWork;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

/** Chooses the implementations of the storage ports. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {

  @Bean
  UnitOfWork unitOfWork() {
    return new TransactionalUnitOfWork();
  }

  @Bean
  LedgerRepository ledger(JdbcClient jdbc) {
    return new JdbcLedger(jdbc);
  }

  @Bean
  LedgerHistory ledgerHistory(JdbcClient jdbc) {
    return new JdbcLedgerHistory(jdbc);
  }

  @Bean
  SourceRepository sources(JdbcClient jdbc) {
    return new JdbcSources(jdbc);
  }

  @Bean
  LegalHoldRepository legalHolds(JdbcClient jdbc) {
    return new JdbcLegalHolds(jdbc);
  }

  @Bean
  RetentionRepository retention(JdbcClient jdbc) {
    return new JdbcRetention(jdbc);
  }

  /** The removal of periods connects as its own role, only when it runs (FR-024). */
  @Bean
  PeriodRemovalRepository periodRemoval(DataSourceProperties database, AuditProperties properties) {
    DriverManagerDataSource source =
        new DriverManagerDataSource(
            database.determineUrl(),
            properties.retention().username(),
            properties.retention().password());
    return new JdbcPeriodRemoval(JdbcClient.create(source));
  }

  @Bean
  MessageHousekeeping housekeeping(JdbcClient jdbc, AuditProperties properties) {
    return new JdbcHousekeeping(jdbc, properties.relaySlot());
  }

  @Bean
  HoldEventPublisher holdEvents(JdbcClient jdbc, JsonMapper json, CurrentTrace trace) {
    return new OutboxHoldEvents(jdbc, json, trace);
  }
}
