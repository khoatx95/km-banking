package com.kbi.onboarding.bootstrap;

import com.kbi.onboarding.adapter.out.persistence.JdbcApplicationRecords;
import com.kbi.onboarding.adapter.out.persistence.JdbcCommands;
import com.kbi.onboarding.adapter.out.persistence.JdbcRecoveryList;
import com.kbi.onboarding.adapter.out.persistence.JdbcRetention;
import com.kbi.onboarding.adapter.out.persistence.JdbcStepRequests;
import com.kbi.onboarding.adapter.out.persistence.JdbcTermsAcceptances;
import com.kbi.onboarding.adapter.out.persistence.JdbcTimers;
import com.kbi.onboarding.adapter.out.persistence.JdbcWorkflows;
import com.kbi.onboarding.adapter.out.persistence.Sha256Fingerprints;
import com.kbi.onboarding.adapter.out.persistence.TransactionalUnitOfWork;
import com.kbi.onboarding.application.port.out.ApplicationRecords;
import com.kbi.onboarding.application.port.out.Commands;
import com.kbi.onboarding.application.port.out.Fingerprints;
import com.kbi.onboarding.application.port.out.RecoveryList;
import com.kbi.onboarding.application.port.out.RetentionRepository;
import com.kbi.onboarding.application.port.out.StepRequests;
import com.kbi.onboarding.application.port.out.TermsAcceptances;
import com.kbi.onboarding.application.port.out.Timers;
import com.kbi.onboarding.application.port.out.UnitOfWork;
import com.kbi.onboarding.application.port.out.Workflows;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Chooses the implementations of the storage ports of the workflow. */
@Configuration(proxyBeanMethods = false)
class PersistenceConfig {
  @Bean
  UnitOfWork unitOfWork() {
    return new TransactionalUnitOfWork();
  }

  @Bean
  Workflows workflows(JdbcClient jdbc) {
    return new JdbcWorkflows(jdbc);
  }

  @Bean
  TermsAcceptances termsAcceptances(JdbcClient jdbc) {
    return new JdbcTermsAcceptances(jdbc);
  }

  @Bean
  RecoveryList recoveryList(JdbcClient jdbc) {
    return new JdbcRecoveryList(jdbc);
  }

  @Bean
  Commands commands(JdbcClient jdbc) {
    return new JdbcCommands(jdbc);
  }

  @Bean
  Timers timers(JdbcClient jdbc) {
    return new JdbcTimers(jdbc);
  }

  @Bean
  StepRequests stepRequests(JdbcClient jdbc) {
    return new JdbcStepRequests(jdbc);
  }

  @Bean
  Fingerprints fingerprints() {
    return new Sha256Fingerprints();
  }

  @Bean
  ApplicationRecords applicationRecords(JdbcClient jdbc) {
    return new JdbcApplicationRecords(jdbc);
  }

  @Bean
  RetentionRepository retentionRepository(JdbcClient jdbc) {
    return new JdbcRetention(jdbc);
  }
}
