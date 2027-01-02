package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.CustomerDataGateway;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.Inbox;
import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.application.port.out.RecoveryCredentials;
import com.kbi.identity.application.port.out.RecoveryEvents;
import com.kbi.identity.application.port.out.RecoveryTimers;
import com.kbi.identity.application.port.out.SimOwnerGateway;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.service.RecoveryChanges;
import com.kbi.identity.application.service.RecoveryDueService;
import com.kbi.identity.application.service.RecoveryResultService;
import com.kbi.identity.application.service.ReplacementService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The results, the due work and the replacement of a recovery. */
@Configuration(proxyBeanMethods = false)
class RecoveryJobConfig {
  @Bean
  RecoveryResultService recoveryResultService(
      RecoveryResultService.Ports ports, RecoveryChanges changes, Clock clock) {
    return new RecoveryResultService(ports, changes, clock);
  }

  @Bean
  RecoveryResultService.Ports recoveryResultPorts(
      UnitOfWork unitOfWork, Inbox inbox, RecoveryChanges.Store store, RecoveryChanges.Work work) {
    return new RecoveryResultService.Ports(
        unitOfWork, inbox, store.recoveries(), store.checks(), work.commands(), work.timers());
  }

  @Bean
  ReplacementService replacementService(
      ReplacementService.Credentials credentials,
      RecoveryChanges.Store store,
      RecoveryTimers timers,
      RecoveryEvents events,
      RecoveryChanges changes) {
    var ports =
        new ReplacementService.Ports(
            credentials, store.suspensions(), store.checks(), timers, events);
    return new ReplacementService(ports, changes);
  }

  @Bean
  ReplacementService.Credentials replacementCredentials(
      Devices devices, Passkeys passkeys, RecoveryCredentials recoveries) {
    return new ReplacementService.Credentials(devices, passkeys, recoveries);
  }

  @Bean
  RecoveryDueService recoveryDueService(
      RecoveryDueService.Ports ports,
      RecoveryDueService.Asking asking,
      RecoveryChanges changes,
      ReplacementService replacement,
      ServiceProperties properties) {
    return new RecoveryDueService(
        ports, asking, changes, replacement, properties.features().recoveryEnabled());
  }

  @Bean
  RecoveryDueService.Ports recoveryDuePorts(
      UnitOfWork unitOfWork, RecoveryChanges.Work work, Clock clock) {
    return new RecoveryDueService.Ports(unitOfWork, work.timers(), work.commands(), clock);
  }

  @Bean
  RecoveryDueService.Asking recoveryAsking(
      RecoveryChanges.Store store, CustomerDataGateway customerData, SimOwnerGateway operator) {
    return new RecoveryDueService.Asking(
        store.recoveries(), store.checks(), store.subjects(), customerData, operator);
  }
}
