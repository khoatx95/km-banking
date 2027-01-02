package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryChecks;
import com.kbi.identity.application.port.out.RecoveryCommands;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.RecoveryEvents;
import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.application.port.out.StepRequests;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.service.KeyedSteps;
import com.kbi.identity.application.service.RecoveryChanges;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The parts that every recovery use case shares (SAD-005). */
@Configuration(proxyBeanMethods = false)
class RecoveryConfig {
  @Bean
  RecoveryChanges recoveryChanges(
      RecoveryChanges.Store store, RecoveryChanges.Work work, RecoveryChanges.Outputs outputs) {
    return new RecoveryChanges(store, work, outputs);
  }

  @Bean
  RecoveryChanges.Store recoveryStore(
      Recoveries recoveries,
      RecoveryCredentials credentials,
      RecoveryChecks checks,
      Subjects subjects,
      Suspensions suspensions) {
    return new RecoveryChanges.Store(recoveries, credentials, checks, subjects, suspensions);
  }

  @Bean
  RecoveryChanges.Work recoveryWork(RecoveryCommands commands, RecoveryTimers timers) {
    return new RecoveryChanges.Work(commands, timers);
  }

  @Bean
  RecoveryChanges.Outputs recoveryOutputs(
      RecoveryEvents events, AuditTrail audit, RecoverySignals signals) {
    return new RecoveryChanges.Outputs(events, audit, signals);
  }

  @Bean
  KeyedSteps keyedSteps(StepRequests requests, OneTimeSecrets secrets) {
    return new KeyedSteps(requests, secrets);
  }
}
