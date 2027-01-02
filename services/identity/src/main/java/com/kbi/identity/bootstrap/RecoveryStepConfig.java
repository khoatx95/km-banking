package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.ConsentGateway;
import com.kbi.identity.application.port.out.OneTimeSecrets;
import com.kbi.identity.application.port.out.PasskeyCeremony;
import com.kbi.identity.application.port.out.RecoveryChallenges;
import com.kbi.identity.application.port.out.Signals;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.service.KeyedSteps;
import com.kbi.identity.application.service.RecoveryChanges;
import com.kbi.identity.application.service.RecoveryPasskeyService;
import com.kbi.identity.application.service.RecoveryStepService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The steps of the new device. */
@Configuration(proxyBeanMethods = false)
class RecoveryStepConfig {
  @Bean
  RecoveryStepService recoveryStepService(
      RecoveryStepService.Ports ports, RecoveryChanges changes, Clock clock) {
    return new RecoveryStepService(ports, changes, clock);
  }

  @Bean
  RecoveryStepService.Ports recoveryStepPorts(
      UnitOfWork unitOfWork,
      RecoveryChanges.Store store,
      KeyedSteps keyed,
      ConsentGateway consents) {
    return new RecoveryStepService.Ports(
        unitOfWork, store.credentials(), keyed, consents, store.recoveries());
  }

  @Bean
  RecoveryPasskeyService recoveryPasskeyService(
      RecoveryPasskeyService.Ports ports, RecoveryChanges changes, Clock clock) {
    return new RecoveryPasskeyService(ports, changes, clock);
  }

  @Bean
  RecoveryPasskeyService.Ports recoveryPasskeyPorts(
      UnitOfWork unitOfWork,
      RecoveryChanges.Store store,
      KeyedSteps keyed,
      RecoveryPasskeyService.Registration registration) {
    return new RecoveryPasskeyService.Ports(unitOfWork, store.credentials(), keyed, registration);
  }

  @Bean
  RecoveryPasskeyService.Registration recoveryRegistration(
      RecoveryChallenges challenges,
      PasskeyCeremony ceremony,
      OneTimeSecrets secrets,
      Signals signals) {
    return new RecoveryPasskeyService.Registration(challenges, ceremony, secrets, signals);
  }
}
