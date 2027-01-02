package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.Recoveries;
import com.kbi.identity.application.port.out.RecoveryChallenges;
import com.kbi.identity.application.port.out.RecoverySignals;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.Suspensions;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.service.AuthenticationService;
import com.kbi.identity.application.service.EarlierProofs;
import com.kbi.identity.application.service.KeyedSteps;
import com.kbi.identity.application.service.ObjectionService;
import com.kbi.identity.application.service.OldDeviceService;
import com.kbi.identity.application.service.RecoveryChanges;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Objecting and confirming with an earlier credential, and support's objection. */
@Configuration(proxyBeanMethods = false)
class RecoveryObjectionConfig {
  @Bean
  ObjectionService objectionService(
      ObjectionService.Ports ports, RecoveryChanges changes, Clock clock) {
    return new ObjectionService(ports, changes, clock);
  }

  @Bean
  ObjectionService.Ports objectionPorts(
      UnitOfWork unitOfWork,
      ObjectionService.Found found,
      RecoveryChanges.Work work,
      AuditTrail audit,
      RecoverySignals signals) {
    return new ObjectionService.Ports(
        unitOfWork, found, work.commands(), work.timers(), audit, signals);
  }

  @Bean
  ObjectionService.Found objectionFound(
      Subjects subjects, Suspensions accounts, Recoveries recoveries, OneTimeSecrets secrets) {
    return new ObjectionService.Found(subjects, accounts, recoveries, secrets);
  }

  @Bean
  OldDeviceService oldDeviceService(
      OldDeviceService.Ports ports,
      RecoveryChanges changes,
      ObjectionService objections,
      Clock clock) {
    return new OldDeviceService(ports, changes, objections, clock);
  }

  @Bean
  OldDeviceService.Ports oldDevicePorts(
      UnitOfWork unitOfWork,
      EarlierProofs proofs,
      RecoveryChanges.Store store,
      RecoveryChallenges challenges,
      KeyedSteps keyed) {
    return new OldDeviceService.Ports(
        unitOfWork, proofs, store.recoveries(), challenges, store.suspensions(), keyed);
  }

  @Bean
  EarlierProofs earlierProofs(
      AuthenticationService.DeviceStores stores, OneTimeSecrets secrets, Signals signals) {
    return new EarlierProofs(
        new EarlierProofs.Credentials(
            stores.bindings(),
            stores.passkeys(),
            stores.signatures(),
            stores.ceremony(),
            secrets,
            signals));
  }
}
