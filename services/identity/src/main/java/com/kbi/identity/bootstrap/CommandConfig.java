package com.kbi.identity.bootstrap;

import com.kbi.identity.application.port.out.AuditTrail;
import com.kbi.identity.application.port.out.CustomerDataGateway;
import com.kbi.identity.application.port.out.Devices;
import com.kbi.identity.application.port.out.Events;
import com.kbi.identity.application.port.out.Inbox;
import com.kbi.identity.application.port.out.OwnerChecks;
import com.kbi.identity.application.port.out.Passkeys;
import com.kbi.identity.application.port.out.RetentionRepository;
import com.kbi.identity.application.port.out.SimOwnerGateway;
import com.kbi.identity.application.port.out.Subjects;
import com.kbi.identity.application.port.out.UnitOfWork;
import com.kbi.identity.application.service.CommandEffects;
import com.kbi.identity.application.service.CommandService;
import com.kbi.identity.application.service.CredentialStores;
import com.kbi.identity.application.service.OwnerCheckService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases of the commands of onboarding. */
@Configuration(proxyBeanMethods = false)
class CommandConfig {
  @Bean
  OwnerCheckService ownerCheckService(
      Devices devices,
      Subjects subjects,
      OwnerChecks checks,
      CustomerDataGateway customerData,
      SimOwnerGateway operator) {
    return new OwnerCheckService(devices, subjects, checks, customerData, operator);
  }

  @Bean
  CommandEffects commandEffects(
      Devices devices,
      Passkeys passkeys,
      OwnerChecks checks,
      Events events,
      RetentionRepository retention,
      AuditTrail audit) {
    return new CommandEffects(
        new CredentialStores(devices, passkeys, checks), events, retention, audit);
  }

  @Bean
  CommandService commandService(
      UnitOfWork unitOfWork, Inbox inbox, CommandEffects effects, OwnerCheckService owners) {
    return new CommandService(unitOfWork, inbox, effects, owners);
  }
}
