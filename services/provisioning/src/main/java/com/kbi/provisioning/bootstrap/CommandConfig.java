package com.kbi.provisioning.bootstrap;

import com.kbi.provisioning.application.port.out.Applicants;
import com.kbi.provisioning.application.port.out.AuditTrail;
import com.kbi.provisioning.application.port.out.CoreBank;
import com.kbi.provisioning.application.port.out.Events;
import com.kbi.provisioning.application.port.out.Inbox;
import com.kbi.provisioning.application.port.out.Proofs;
import com.kbi.provisioning.application.port.out.Requests;
import com.kbi.provisioning.application.port.out.RetentionRepository;
import com.kbi.provisioning.application.port.out.Signals;
import com.kbi.provisioning.application.port.out.UnitOfWork;
import com.kbi.provisioning.application.service.ClosureService;
import com.kbi.provisioning.application.service.EvidenceService;
import com.kbi.provisioning.application.service.Opening;
import com.kbi.provisioning.application.service.OpeningStatusService;
import com.kbi.provisioning.application.service.ProvisioningService;
import com.kbi.provisioning.application.service.Stores;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Connects the use cases of the commands and of the owners' events. */
@Configuration(proxyBeanMethods = false)
class CommandConfig {
  @Bean
  Stores stores(
      UnitOfWork unitOfWork,
      Inbox inbox,
      Requests requests,
      Events events,
      AuditTrail audit,
      Signals signals) {
    return new Stores(unitOfWork, inbox, requests, events, audit, signals);
  }

  @Bean
  ProvisioningService provisioningService(
      Stores stores, Proofs proofs, Applicants applicants, CoreBank bank, Clock clock) {
    return new ProvisioningService(stores, proofs, new Opening(applicants, bank), clock);
  }

  @Bean
  ClosureService closureService(
      Stores stores, CoreBank bank, RetentionRepository retention, Clock clock) {
    return new ClosureService(stores, bank, retention, clock);
  }

  @Bean
  EvidenceService evidenceService(UnitOfWork unitOfWork, Inbox inbox, Proofs proofs) {
    return new EvidenceService(unitOfWork, inbox, proofs);
  }

  @Bean
  OpeningStatusService openingStatusService(Requests requests) {
    return new OpeningStatusService(requests);
  }
}
