package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.DeviceSignatures;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryChallenges;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.RecoveryEvents;
import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.StepTokens;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.port.out.Verifications;
import com.kbi.identity.application.service.KeyedSteps;
import com.kbi.identity.application.service.RecoveryAccessService;
import com.kbi.identity.application.service.RecoveryChanges;
import com.kbi.identity.application.service.RecoveryStartService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Starting a recovery and getting its token (PRD-005 FR-005 to FR-008). */
@Configuration(proxyBeanMethods = false)
class RecoveryStartConfig {
  @Bean
  RecoveryStartService recoveryStartService(
      RecoveryStartService.Ports ports,
      ServiceProperties properties,
      RecoveryChanges changes,
      Clock clock) {
    var flags =
        new RecoveryStartService.Flags(
            properties.features().recoveryEnabled(), properties.recovery().reviewEveryCase());
    return new RecoveryStartService(ports, flags, changes, clock);
  }

  @Bean
  RecoveryStartService.Ports recoveryStartPorts(
      UnitOfWork unitOfWork,
      RecoveryStartService.Proven proven,
      RecoveryChanges.Store store,
      RecoveryTimers timers,
      DeviceSignatures signatures,
      KeyedSteps keyed,
      RecoveryStartService.Outputs outputs) {
    return new RecoveryStartService.Ports(
        unitOfWork,
        proven,
        store.recoveries(),
        store.credentials(),
        timers,
        signatures,
        keyed,
        outputs);
  }

  @Bean
  RecoveryStartService.Proven recoveryStartProven(
      Verifications verifications, Subjects subjects, Suspensions accounts) {
    return new RecoveryStartService.Proven(verifications, subjects, accounts);
  }

  @Bean
  RecoveryStartService.Outputs recoveryStartOutputs(
      RecoveryEvents events, AuditTrail audit, RecoverySignals signals) {
    return new RecoveryStartService.Outputs(events, audit, signals);
  }

  @Bean
  RecoveryAccessService recoveryAccessService(
      UnitOfWork unitOfWork,
      RecoveryAccessService.Stores stores,
      RecoveryAccessService.Proofs proofs,
      Clock clock) {
    return new RecoveryAccessService(unitOfWork, stores, proofs, clock);
  }

  @Bean
  RecoveryAccessService.Stores recoveryAccessStores(
      Recoveries recoveries,
      RecoveryCredentials credentials,
      RecoveryChallenges challenges,
      Devices devices) {
    return new RecoveryAccessService.Stores(recoveries, credentials, challenges, devices);
  }

  @Bean
  RecoveryAccessService.Proofs recoveryAccessProofs(
      DeviceSignatures signatures, StepTokens tokens, OneTimeSecrets secrets, Signals signals) {
    return new RecoveryAccessService.Proofs(signatures, tokens, secrets, signals);
  }
}
