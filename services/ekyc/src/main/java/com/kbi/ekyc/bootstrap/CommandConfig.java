package com.kbi.ekyc.bootstrap;

import com.kbi.ekyc.application.port.out.AuditTrail;
import com.kbi.ekyc.application.port.out.Captures;
import com.kbi.ekyc.application.port.out.Checks;
import com.kbi.ekyc.application.port.out.CustomerData;
import com.kbi.ekyc.application.port.out.Events;
import com.kbi.ekyc.application.port.out.Inbox;
import com.kbi.ekyc.application.port.out.RecoveryRecords;
import com.kbi.ekyc.application.port.out.RetentionRepository;
import com.kbi.ekyc.application.port.out.Signals;
import com.kbi.ekyc.application.port.out.UnitOfWork;
import com.kbi.ekyc.application.port.out.Verification;
import com.kbi.ekyc.application.service.CommandService;
import com.kbi.ekyc.application.service.Examination;
import com.kbi.ekyc.application.service.RecoveryExamination;
import com.kbi.ekyc.application.service.RecoveryService;
import com.kbi.ekyc.domain.EkycPolicy;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The handling of the commands and statuses. */
@Configuration(proxyBeanMethods = false)
class CommandConfig {
  @Bean
  Examination examination(Captures captures, CustomerData customerData, Verification verification) {
    return new Examination(captures, customerData, verification);
  }

  @Bean
  CommandService commandService(
      CommandService.Ports ports, Examination examination, EkycPolicy policy, Clock clock) {
    return new CommandService(ports, examination, policy, clock);
  }

  @Bean
  RecoveryService recoveryService(
      RecoveryService.Ports ports,
      Captures captures,
      CustomerData customerData,
      Verification verification,
      EkycPolicy policy,
      Clock clock) {
    var examination = new RecoveryExamination(captures, customerData, verification);
    return new RecoveryService(ports, examination, policy, clock);
  }

  @Bean
  RecoveryService.Ports recoveryPorts(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Checks checks,
      Events events,
      RecoveryRecords recoveries,
      AuditTrail audit,
      Signals signals) {
    return new RecoveryService.Ports(unitOfWork, inbox, checks, events, recoveries, audit, signals);
  }

  @Bean
  CommandService.Ports commandPorts(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Checks checks,
      Events events,
      CustomerData customerData,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals) {
    return new CommandService.Ports(
        unitOfWork, inbox, checks, events, customerData, retention, audit, signals);
  }
}
