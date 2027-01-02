package com.kbi.identity.bootstrap;

import com.kbi.identity.adapter.out.metrics.MicrometerRecoverySignals;
import com.kbi.identity.adapter.out.persistence.JdbcRecoveries;
import com.kbi.identity.adapter.out.persistence.JdbcRecoveryChallenges;
import com.kbi.identity.adapter.out.persistence.JdbcRecoveryChecks;
import com.kbi.identity.adapter.out.persistence.JdbcRecoveryCommands;
import com.kbi.identity.adapter.out.persistence.JdbcRecoveryCredentials;
import com.kbi.identity.adapter.out.persistence.JdbcRecoveryErasures;
import com.kbi.identity.adapter.out.persistence.JdbcRecoveryTimers;
import com.kbi.identity.adapter.out.persistence.Outbox;
import com.kbi.identity.adapter.out.persistence.OutboxRecoveryEvents;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryChallenges;
import com.kbi.identity.application.port.out.RecoveryChecks;
import com.kbi.identity.application.port.out.RecoveryCommands;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.RecoveryErasures;
import com.kbi.identity.application.port.out.RecoveryEvents;
import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.application.port.out.RecoveryTimers;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The tables and events of the recoveries. */
@Configuration(proxyBeanMethods = false)
class RecoveryStoreConfig {
  @Bean
  Recoveries recoveries(JdbcClient jdbc) {
    return new JdbcRecoveries(jdbc);
  }

  @Bean
  RecoveryCredentials recoveryCredentials(JdbcClient jdbc, OneTimeSecrets secrets) {
    return new JdbcRecoveryCredentials(jdbc, secrets);
  }

  @Bean
  RecoveryChecks recoveryChecks(JdbcClient jdbc) {
    return new JdbcRecoveryChecks(jdbc);
  }

  @Bean
  RecoveryCommands recoveryCommands(JdbcClient jdbc) {
    return new JdbcRecoveryCommands(jdbc);
  }

  @Bean
  RecoveryTimers recoveryTimers(JdbcClient jdbc) {
    return new JdbcRecoveryTimers(jdbc);
  }

  @Bean
  RecoveryChallenges recoveryChallenges(JdbcClient jdbc) {
    return new JdbcRecoveryChallenges(jdbc);
  }

  @Bean
  RecoveryErasures recoveryErasures(JdbcClient jdbc) {
    return new JdbcRecoveryErasures(jdbc);
  }

  @Bean
  RecoveryEvents recoveryEvents(Outbox outbox) {
    return new OutboxRecoveryEvents(outbox);
  }

  @Bean
  RecoverySignals recoverySignals(MeterRegistry registry) {
    return new MicrometerRecoverySignals(registry);
  }
}
