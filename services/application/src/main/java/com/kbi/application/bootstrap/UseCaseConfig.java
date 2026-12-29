package com.kbi.application.bootstrap;

import com.kbi.application.application.port.out.ApplicationRecords;
import com.kbi.application.application.port.out.AuditTrail;
import com.kbi.application.application.port.out.ConsentRepository;
import com.kbi.application.application.port.out.CustomerDataRepository;
import com.kbi.application.application.port.out.Fingerprints;
import com.kbi.application.application.port.out.Inbox;
import com.kbi.application.application.port.out.MessageHousekeeping;
import com.kbi.application.application.port.out.ReplaySwitch;
import com.kbi.application.application.port.out.RequestKeys;
import com.kbi.application.application.port.out.RetentionRepository;
import com.kbi.application.application.port.out.Signals;
import com.kbi.application.application.port.out.UnitOfWork;
import com.kbi.application.application.service.ConsentService;
import com.kbi.application.application.service.CustomerDataService;
import com.kbi.application.application.service.ErasureService;
import com.kbi.application.application.service.Keyed;
import com.kbi.application.application.service.LifecycleService;
import com.kbi.application.application.service.ReplayService;
import com.kbi.application.application.service.UpkeepService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the use cases. */
@Configuration(proxyBeanMethods = false)
class UseCaseConfig {

  @Bean
  Keyed keyed(
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      RequestKeys keys,
      Fingerprints fingerprints) {
    return new Keyed(unitOfWork, records, keys, fingerprints);
  }

  @Bean
  ConsentService consentService(
      Keyed keyed,
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      ConsentRepository consents,
      AuditTrail audit,
      Clock clock) {
    return new ConsentService(keyed, unitOfWork, records, consents, audit, clock);
  }

  @Bean
  CustomerDataService customerDataService(
      Keyed keyed,
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      ConsentRepository consents,
      CustomerDataRepository versions,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    return new CustomerDataService(
        keyed, unitOfWork, records, consents, versions, audit, signals, clock);
  }

  @Bean
  LifecycleService lifecycleService(
      UnitOfWork unitOfWork, Inbox inbox, RetentionRepository retention, AuditTrail audit) {
    return new LifecycleService(unitOfWork, inbox, retention, audit);
  }

  @Bean
  ErasureService erasureService(
      UnitOfWork unitOfWork,
      ApplicationRecords records,
      RetentionRepository retention,
      AuditTrail audit,
      Signals signals,
      Clock clock) {
    return new ErasureService(unitOfWork, records, retention, audit, signals, clock);
  }

  @Bean
  UpkeepService upkeepService(
      UnitOfWork unitOfWork, AuditTrail audit, MessageHousekeeping housekeeping, Clock clock) {
    return new UpkeepService(unitOfWork, audit, housekeeping, clock);
  }

  @Bean
  ReplayService replayService(ReplaySwitch replaySwitch, UnitOfWork unitOfWork, AuditTrail audit) {
    return new ReplayService(replaySwitch, unitOfWork, audit);
  }
}
